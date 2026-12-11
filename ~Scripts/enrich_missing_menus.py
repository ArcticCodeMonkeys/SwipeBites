# AI-generated: written with Gemini (Gemini CLI / Antigravity) and reviewed by Josh.
# The requirements and plan are in ~Documentation/genai/menu-collection/.
"""
Free ($0) menu & menu-photo enrichment pass for KW restaurants still missing `menu_items`.

Unlike `collect_menus.py`, this script is strictly additive: it ONLY targets restaurants
in `~Scripts/kw_restaurants.json` that do not yet have `menu_items` (leaving all 250+
Uber Eats and verified menus intact).

Enrichment pipeline (zero paid third-party scraping APIs):
  Stage 1 — Website + External Ordering Platforms + PDF Menus + Menu Images (FREE HTTP)
      * Scrapes restaurant websites (`menu_url`), including external ordering portals
        linked from the site (Toast, Square, Clover, Popmenu, GloriaFood, ChowNow,
        Order.online, BentoBox, TouchBistro, Ritual, Moduurn, UEAT, Slice, etc.).
      * Extracts items from JSON-LD (`MenuItem` / `Product`), embedded menu JSON
        (`__NEXT_DATA__` / Square / Toast / Popmenu blobs), and HTML dish+price blocks.
      * Parses `.pdf` menus (uses `pypdf` / `PyPDF2` / `fitz` / `pdfplumber` if installed,
        with a built-in pure-Python FlateDecode PDF text extractor fallback).
      * Discovers direct menu image URLs (`menu_photo_urls`) embedded on `/menu` pages.
  Stage 2 — Google Places Reviews & Newly Discovered Websites (existing Google Places key)
      * Fetches `websiteUri`, `reviews`, and `photos` for remaining restaurants via
        `places:searchText` (skip with `--skip-google`).
      * Re-runs Stage 1 if Google Places provides a website we hadn't scraped yet.
      * Extracts real dishes explicitly mentioned by diners in Google customer reviews.
  Stage 3 — Sibling KW Branch Propagation
      * Shares newly discovered `menu_items` across sibling KW branches of the same brand.
  Stage 4 — Supabase Sync
      * Patches updated rows in `public.locations` (syncs `menu_photo_urls` automatically
        once `~Scripts/add_menu_photo_urls.sql` has been run in Supabase SQL Editor).

Usage:
  python ~Scripts/enrich_missing_menus.py
  python ~Scripts/enrich_missing_menus.py --dry-run
  python ~Scripts/enrich_missing_menus.py --skip-google
  python ~Scripts/enrich_missing_menus.py --sync-only
  python ~Scripts/enrich_missing_menus.py --clean-reviews
"""

import argparse
import concurrent.futures
import html
import io
import json
import logging
import os
import re
import ssl
import urllib.error
import urllib.parse
import urllib.request
import zlib

# Silence noisy font/EOF warnings from malformed restaurant menu PDFs
logging.getLogger("pypdf").setLevel(logging.ERROR)

from collect_apify_menus import propagate_within_kw_branches
from collect_data import load_google_key, norm_key
from collect_menus import (
    SKIP_PHRASES,
    check_supabase_menu_columns,
    extract_jsonld_menu_items,
    fetch_supabase_locations,
    patch_supabase_location,
    resolve_photo_with_retry,
    scrape_menu_items_from_html,
)
from enrich_restaurants import load_env_vars


USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
)

# Ordering & digital menu platforms commonly linked from local KW restaurant websites
ORDERING_DOMAINS = (
    "toasttab.com",
    "square.site",
    "squareup.com",
    "clover.com",
    "popmenu.com",
    "gloriafood.com",
    "foodbooking.com",
    "order.online",
    "order.store",
    "chownow.com",
    "menufy.com",
    "slicelife.com",
    "slice.com",
    "getbento.com",
    "bentobox.com",
    "spoton.com",
    "touchbistro.com",
    "ritual.co",
    "moduurn.com",
    "ueat.io",
    "lightspeed.app",
    "singleplatform.com",
    "orderlina.com",
    "upmenu.com",
    "flipdish.com",
    "myorderbox.com",
    "tuckerbox.ca",
    "ambassador.ai",
)

BAD_IMAGE_PATTERNS = (
    "static.parastorage.com/services/restaurant-menus-showcase",
    "static.parastorage.com/services/wix-",
    "menu-images-static.skipthedishes.com",
    "mega_menu", "mega-menu", "megamenu",
    "hero_", "hero-", "home-page", "home_page", "/banners/", "/banner/", "homepage",
    "logo", "icon", "favicon", "avatar", "sprite", "pixel", "spacer", "1x1",
    "blank", "transparent", "placeholder", "spinner", "loading", "wp-emoji",
    "facebook", "instagram", "twitter", "tiktok", "yelp", "tripadvisor",
    "google-play", "app-store", "badge", "award", "banner-bg", "arrow",
    "close", "search", "cart", "star", "rating", ".svg", ".ico", ".gif",
    "rewards", "promo", "gift-card", "giftcard", "flyer", "top-restaurants",
)

PDF_SKIP_WORDS = set(SKIP_PHRASES) | {
    "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
    "waterloo", "kitchener", "ontario", "canada", "king st", "university ave",
    "hours", "open ", "closed", "tel:", "phone", "email", "www.", "http",
    "gluten free", "vegetarian", "vegan", "spicy", "mild", "medium", "large",
    "small", "regular", "serves ", "choice of", "served with", "includes ",
    "all prices", "taxes", "hst", "gratuity", "allergies", "allergy",
    "appetizers", "entrees", "mains", "desserts", "beverages", "drinks",
    "sides", "specials", "combos", "lunch menu", "dinner menu", "breakfast menu",
}

# --- Review Dish Extraction Vocabularies ---
ICONIC_DISHES = [
    "butter chicken", "chicken tikka masala", "tikka masala", "garlic naan",
    "palak paneer", "shahi paneer", "paneer tikka", "chana masala", "aloo gobi",
    "dal makhani", "mango lassi", "gulab jamun", "goat curry", "lamb curry",
    "chicken biryani", "lamb biryani", "goat biryani", "veg biryani", "vegetable biryani",
    "masala dosa", "mysore dosa", "pani puri", "samosa chaat", "papdi chaat", "paneer butter masala",
    "tandoori chicken", "chilli chicken", "hakka noodles", "gobi manchurian", "malai kofta",
    "rogan josh", "saag paneer", "butter naan", "lamb shank",
    "pad thai", "pad see ew", "pad kee mao", "drunken noodles", "tom yum",
    "tom kha", "green curry", "red curry", "massaman curry", "panang curry",
    "mango sticky rice", "beef pho", "chicken pho", "banh mi", "spring rolls",
    "egg rolls", "wonton soup", "hot and sour soup", "xiao long bao", "soup dumplings",
    "dim sum", "peking duck", "general tso chicken", "mapo tofu", "beef noodle soup",
    "hand pulled noodles", "scallion pancake", "kung pao chicken", "orange chicken",
    "dan dan noodles", "beef brisket", "beef tongue", "pork jowl", "wagyu beef",
    "pork belly", "beef bulgogi", "pork bulgogi", "beef galbi", "short ribs",
    "spicy pork", "korean fried chicken", "kimchi pancake", "seafood pancake",
    "kimchi fried rice", "bibimbap", "japchae", "tteokbokki", "army stew",
    "tonkotsu ramen", "miso ramen", "shoyu ramen", "spicy miso ramen",
    "chicken katsu", "pork katsu", "katsu curry", "salmon sashimi", "spicy salmon",
    "spicy tuna", "california roll", "dragon roll", "dynamite roll", "rainbow roll",
    "beef tataki", "chicken teriyaki", "salmon teriyaki", "unagi don", "takoyaki",
    "chicken karaage", "agedashi tofu", "shrimp tempura", "pork gyoza", "poke bowl",
    "katsu don", "gyudon", "okonomiyaki", "tamago sushi",
    "eggs benedict", "french toast", "avocado toast", "pancake stack", "belgian waffle",
    "breakfast burrito", "breakfast sandwich", "western omelette", "veggie omelette",
    "huevos rancheros", "shakshuka", "fish and chips", "mac and cheese", "chicken and waffles",
    "crispy home fries", "home fries", "eggs florentine", "corned beef", "montreal smoked meat",
    "pulled pork", "smoked meat", "reuben sandwich", "club sandwich", "grilled cheese",
    "philly cheesesteak", "smash burger", "bacon cheeseburger", "veggie burger",
    "chicken wings", "chicken tenders", "chicken fingers", "chicken schnitzel",
    "pork schnitzel", "jaeger schnitzel", "steak frites", "prime rib", "baby back ribs",
    "beef dip", "french dip", "chicken parm", "chicken parmigiana", "veal parm",
    "fettuccine alfredo", "spaghetti carbonara", "penne alla vodka", "baked brie",
    "crab cakes", "beef tartare", "lobster bisque", "onion rings", "mozzarella sticks",
    "caesar salad", "greek salad", "cobb salad", "french onion soup", "clam chowder",
    "lobster roll", "fish tacos", "birria tacos", "beef tacos", "chicken tacos",
    "chicken shawarma", "beef shawarma", "mixed shawarma", "falafel wrap",
    "shawarma poutine", "shawarma platter", "shawarma wrap", "jerk chicken", "curry goat",
    "jollof rice", "beef patty", "oxtail stew",
    "chicken souvlaki", "pork souvlaki", "lamb souvlaki", "lamb kebab", "chicken kebab",
    "margherita pizza", "pepperoni pizza", "cheese pizza", "meat lovers pizza",
    "neapolitan pizza", "garlic bread", "fried calamari", "buffalo wings",
    "iced matcha", "matcha latte", "iced latte", "chai latte", "caramel macchiato",
    "flat white", "cold brew", "iced cappuccino", "london fog", "cortado", "affogato",
    "almond croissant", "chocolate croissant", "sesame bagel", "everything bagel",
    "cinnamon roll", "apple fritter", "carrot cake", "tiramisu", "creme brulee",
    "brown sugar milk tea", "taro milk tea", "bubble tea", "fruit tea", "mango bingsu",
    "matcha bingsu", "bubble waffle",
]

FOOD_NOUNS_RE = (
    r"(?:ramen|noodles?|pho|sushi|sashimi|nigiri|maki|rolls?|tempura|gyoza|katsu|udon|teriyaki|"
    r"bibimbap|bulgogi|galbi|kalbi|burgers?|cheeseburgers?|sliders?|pizza|pasta|lasagna|risotto|"
    r"gnocchi|ravioli|shawarma|platters?|wraps?|tacos?|burritos?|quesadillas?|enchiladas?|fajitas?|"
    r"nachos?|curry|biryani|dosa|idli|paneer|naan|samosas?|tikka|korma|vindaloo|thali|chaat|pakora|"
    r"momos?|dumplings?|wontons?|baos?|pancakes?|waffles?|benedict|benny|omelette|omelet|skillet|"
    r"toast|hashbrowns?|latte|cappuccino|espresso|mocha|matcha|chai|croissant|scone|muffin|bagel|"
    r"donut|doughnut|brownie|cheesecake|crepe|gelato|sandwich|panini|sub|wings|poutine|fries|"
    r"steak|ribs|brisket|schnitzel|calamari|chowder|soup|salad|kebab|kabob|falafel|hummus|gyro|"
    r"souvlaki|baklava|manakish|boba|smoothie|milk\s+tea|fried\s+rice|chow\s+mein|lo\s+mein|"
    r"hot\s*pot|satay|tenders|pork|chicken|beef|salmon|shrimp|lamb|tofu|duck)"
)

# Strict culinary-only modifier whitelist for Tier 2 ([Modifier] + [Food Noun]) review extraction.
# Prevents negative/opinion/texture complaints (e.g. "rubbery chewy fatty beef") from ever matching.
CULINARY_MODIFIERS = {
    # Proteins & meats
    "chicken", "beef", "pork", "lamb", "goat", "duck", "turkey", "bacon", "ham", "sausage",
    "chorizo", "pepperoni", "prosciutto", "salami", "brisket", "steak", "ribeye", "sirloin",
    "wagyu", "chuck", "veal", "salmon", "tuna", "shrimp", "prawn", "crab", "lobster",
    "scallop", "squid", "calamari", "cod", "haddock", "halibut", "fish", "seafood", "eel",
    "unagi", "tamago", "tofu", "paneer", "egg", "eggs", "halloumi", "tempeh", "veggie",
    "vegetable", "vegetarian", "vegan", "mixed", "combo", "family",
    # Sauces, cheeses, flavors & spices
    "spicy", "sweet", "sour", "garlic", "ginger", "sesame", "teriyaki", "miso", "shoyu",
    "tonkotsu", "shio", "kimchi", "bulgogi", "bbq", "barbecue", "buffalo", "honey", "maple",
    "truffle", "pesto", "alfredo", "marinara", "bolognese", "carbonara", "vodka", "butter",
    "cheese", "cheesy", "cheddar", "mozzarella", "parmesan", "feta", "brie", "ricotta",
    "swiss", "gouda", "curry", "masala", "tikka", "tandoori", "vindaloo", "korma", "saag",
    "palak", "chana", "dal", "malai", "satay", "peanut", "coconut", "mango", "avocado",
    "lemon", "lime", "orange", "apple", "berry", "strawberry", "blueberry", "banana",
    "peach", "pineapple", "matcha", "taro", "chai", "vanilla", "chocolate", "caramel",
    "mocha", "hazelnut", "cinnamon", "pumpkin", "pistachio", "almond", "walnut", "pecan",
    "espresso", "black", "green", "red", "yellow", "white", "brown", "golden", "pepper",
    "chili", "chilli", "jalapeno", "chipotle", "cajun", "jerk", "shawarma", "falafel",
    "wonton", "katsu", "tempura", "gyoza", "birria", "al", "pastor", "carnitas", "carne",
    "asada", "pollo", "barbacoa", "tandoor", "achari", "kadai", "karahi", "bhuna",
    # Regional / named styles
    "thai", "korean", "japanese", "chinese", "indian", "hakka", "szechuan", "sichuan",
    "cantonese", "vietnamese", "greek", "italian", "mexican", "french", "turkish",
    "lebanese", "persian", "mediterranean", "montreal", "philly", "california", "dragon",
    "dynamite", "rainbow", "volcano", "philadelphia", "vancouver", "tokyo", "chicago",
    "western", "classic", "house", "signature", "supreme", "deluxe", "loaded", "double",
    "triple", "smash", "club", "reuben", "caesar", "cobb", "margherita", "neapolitan",
    "hawaiian", "belgian", "benedict", "florentine", "jaeger", "parmigiana",
    # Positive culinary preparations & ingredients
    "crispy", "crunchy", "fried", "grilled", "roasted", "braised", "smoked", "baked",
    "steamed", "seared", "sauteed", "charred", "blackened", "breaded", "battered",
    "pulled", "shredded", "stuffed", "glazed", "marinated", "pickled", "iced", "frozen",
    "blended", "whipped", "toasted", "caramelized", "poached", "scrambled", "home",
    "mushroom", "spinach", "tomato", "onion", "eggplant", "cauliflower", "broccoli",
    "potato", "yam", "corn", "bean", "lentil", "chickpea", "cabbage", "cucumber",
    "basil", "cilantro", "mint", "scallion", "sourdough", "brioche", "rye", "pretzel",
    "everything", "poppy", "oat", "soy", "milk", "fruit", "bubble", "pulled",
}

GENERIC_SINGLE_NOUNS = {
    "chicken", "beef", "pork", "salmon", "shrimp", "lamb", "tofu", "duck",
    "soup", "salad", "fries", "rice", "toast", "sub", "wrap", "wraps",
    "roll", "rolls", "platter", "platters", "pizza", "pasta", "burger", "burgers",
    "sandwich", "taco", "tacos", "noodle", "noodles", "curry", "tea", "coffee",
    "steak", "ribs", "wings", "latte", "bagel", "muffin", "donut", "cake", "meat",
}


# --- HTTP Utilities ---
def make_ssl_context() -> ssl.SSLContext:
    ctx = ssl.create_default_context()
    return ctx


def fetch_raw_url(url: str, max_bytes: int = 1_500_000, timeout: int = 9) -> tuple[str, bytes, str]:
    """Returns (content_type, raw_bytes, final_url)."""
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": USER_AGENT,
            "Accept": "text/html,application/xhtml+xml,application/pdf,application/json,*/*;q=0.8",
            "Accept-Language": "en-CA,en;q=0.9",
        },
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        ctype = (resp.headers.get("Content-Type") or "").lower()
        final_url = resp.geturl() or url
        data = resp.read(max_bytes)
        return ctype, data, final_url


# --- PDF Text Extraction (uses pypdf/PyPDF2/fitz/pdfplumber if present, else stdlib fallback) ---
def detect_pdf_backend() -> str:
    for mod in ("pypdf", "PyPDF2", "fitz", "pdfplumber"):
        try:
            __import__(mod)
            return mod
        except ImportError:
            continue
    return "stdlib-fallback"


def _unescape_pdf_literal(s: str) -> str:
    out = []
    i = 0
    n = len(s)
    while i < n:
        ch = s[i]
        if ch == "\\" and i + 1 < n:
            nxt = s[i + 1]
            if nxt == "n":
                out.append("\n")
                i += 2
            elif nxt == "r":
                out.append("\n")
                i += 2
            elif nxt == "t":
                out.append(" ")
                i += 2
            elif nxt in ("(", ")", "\\"):
                out.append(nxt)
                i += 2
            elif nxt in "01234567":
                oct_digits = s[i + 1 : i + 4]
                m = re.match(r"[0-7]{1,3}", oct_digits)
                if m:
                    val = int(m.group(0), 8)
                    if 32 <= val <= 126:
                        out.append(chr(val))
                    i += 1 + len(m.group(0))
                else:
                    i += 2
            else:
                i += 2
        else:
            out.append(ch)
            i += 1
    return "".join(out)


def _extract_pdf_text_stdlib(pdf_bytes: bytes) -> str:
    """Best-effort pure-Python text extraction from standard FlateDecode/plain PDF streams."""
    chunks: list[str] = []
    for m in re.finditer(rb"stream\r?\n(.*?)\r?\nendstream", pdf_bytes, flags=re.S):
        raw = m.group(1)
        decoded = None
        for wbits in (zlib.MAX_WBITS, -zlib.MAX_WBITS):
            try:
                decoded = zlib.decompress(raw, wbits)
                break
            except Exception:
                pass
        if decoded is None:
            decoded = raw
        text = decoded.decode("latin-1", errors="ignore")
        if "BT" not in text:
            continue
        for bt in re.findall(r"BT(.*?)ET", text, flags=re.S):
            line_parts: list[str] = []
            # Match TJ arrays and Tj strings
            for tok in re.finditer(r"\[(.*?)\]\s*TJ|\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj", bt, flags=re.S):
                if tok.group(1) is not None:
                    arr_parts = re.findall(r"\(([^()\\]*(?:\\.[^()\\]*)*)\)", tok.group(1))
                    if arr_parts:
                        line_parts.append("".join(_unescape_pdf_literal(p) for p in arr_parts))
                elif tok.group(2) is not None:
                    line_parts.append(_unescape_pdf_literal(tok.group(2)))
            if line_parts:
                chunks.append("\n".join(line_parts))
    return "\n".join(chunks)


def extract_text_from_pdf_bytes(pdf_bytes: bytes) -> str:
    if not pdf_bytes or not pdf_bytes.lstrip().startswith(b"%PDF"):
        return ""
    try:
        import pypdf  # type: ignore

        reader = pypdf.PdfReader(io.BytesIO(pdf_bytes))
        return "\n".join((p.extract_text() or "") for p in reader.pages[:10])
    except ImportError:
        pass
    except Exception:
        pass

    try:
        import PyPDF2  # type: ignore

        reader = PyPDF2.PdfReader(io.BytesIO(pdf_bytes))
        return "\n".join((p.extract_text() or "") for p in reader.pages[:10])
    except ImportError:
        pass
    except Exception:
        pass

    try:
        import fitz  # type: ignore

        doc = fitz.open(stream=pdf_bytes, filetype="pdf")
        return "\n".join(page.get_text("text") for page in list(doc)[:10])
    except ImportError:
        pass
    except Exception:
        pass

    try:
        import pdfplumber  # type: ignore

        with pdfplumber.open(io.BytesIO(pdf_bytes)) as pdf:
            return "\n".join((p.extract_text() or "") for p in pdf.pages[:10])
    except ImportError:
        pass
    except Exception:
        pass

    return _extract_pdf_text_stdlib(pdf_bytes)


def extract_menu_items_from_plain_text(raw_text: str) -> list[str]:
    """Extracts priced dish lines from PDF text (dotted leaders, inline prices, or 2-line blocks)."""
    if not raw_text:
        return []
    items: list[str] = []
    seen: set[str] = set()

    def valid_price(val_str: str) -> str | None:
        try:
            v = float(val_str)
        except ValueError:
            return None
        if 2.0 <= v <= 160.0:
            return f"${v:.2f}"
        return None

    def add_item(dish_name: str, price_str: str):
        dish_name = re.sub(r"[.\u2026_\-–—]+$", "", dish_name)
        dish_name = re.sub(r"^\d+[\.)]\s*", "", dish_name)
        dish_name = re.sub(r"\s+", " ", dish_name).strip(" -–•|:*#.,/")
        if not (4 <= len(dish_name) <= 55):
            return
        if not re.match(r"^[A-Za-z]", dish_name):
            return
        if re.search(r"\d{3,}", dish_name):
            return
        words = dish_name.split()
        if not (1 <= len(words) <= 8):
            return
        lower = dish_name.lower()
        if any(w in lower for w in PDF_SKIP_WORDS):
            return
        if lower not in seen:
            seen.add(lower)
            label = dish_name.title() if dish_name.isupper() else dish_name
            items.append(f"{label} ({price_str})")

    lines = [re.sub(r"\s+", " ", ln).strip() for ln in raw_text.splitlines()]
    lines = [ln for ln in lines if ln]

    # Pattern 1: "Pad Thai ........ $15.99" or "Pad Thai   15.99"
    inline_re = re.compile(
        r"^([A-Za-z0-9][A-Za-z0-9\s&'’\-/\(\),]{3,52}?)\s*(?:[.\u2026_]{2,}|\s{1,})\s*\$?\s*(\d{1,2}\.\d{2})\b"
    )
    # Pattern 2: "Pad Thai $15" (explicit dollar sign for integer prices)
    inline_dollar_int_re = re.compile(
        r"^([A-Za-z][A-Za-z\s&'’\-/\(\),]{3,50}?)\s*(?:[.\u2026_]{2,}|\s{1,})\s*\$\s*(\d{1,2}(?:\.\d{2})?)\b"
    )
    standalone_price_re = re.compile(r"^\$?\s*(\d{1,2}\.\d{2})$|^\$\s*(\d{1,2})$")

    for idx, line in enumerate(lines):
        if re.search(r"\b(?:am|pm|a\.m\.|p\.m\.)\b", line, flags=re.I):
            continue
        m = inline_re.match(line) or inline_dollar_int_re.match(line)
        if m:
            p = valid_price(m.group(2))
            if p:
                add_item(m.group(1), p)
            continue

        ms = standalone_price_re.match(line)
        if ms and idx >= 1:
            p = valid_price(ms.group(1) or ms.group(2))
            if not p:
                continue
            prev1 = lines[idx - 1]
            prev2 = lines[idx - 2] if idx >= 2 else ""
            if (
                prev2
                and (prev2.isupper() or len(prev2) < len(prev1))
                and 4 <= len(prev2) <= 50
                and not standalone_price_re.match(prev2)
            ):
                add_item(prev2, p)
            elif 4 <= len(prev1) <= 50 and not standalone_price_re.match(prev1):
                add_item(prev1, p)

    return items[:12] if len(items) >= 3 else []


# --- Enhanced Embedded JSON & HTML Menu Extraction ---
def extract_embedded_json_menu_items(raw_html: str) -> list[str]:
    """
    Extracts priced menu items from JSON blobs embedded in ordering platforms
    (Next.js __NEXT_DATA__, Square Online, Toast, Popmenu, BentoBox, GloriaFood, etc.).
    """
    items: list[str] = []
    seen: set[str] = set()

    def try_add(name, price_val):
        if not isinstance(name, str):
            return
        name = html.unescape(re.sub(r"\s+", " ", name)).strip(" -–•|:*#.,")
        if not (3 <= len(name) <= 60) or not re.match(r"^[A-Za-z]", name):
            return
        lower = name.lower()
        if any(w in lower for w in SKIP_PHRASES) or lower in seen:
            return
        if len(name.split()) > 8:
            return

        formatted_price = None
        if isinstance(price_val, dict):
            amt = price_val.get("amount") or price_val.get("value") or price_val.get("price")
            if isinstance(amt, (int, float)) and amt > 0:
                v = float(amt)
                if v >= 200 and v == int(v):
                    v /= 100.0
                if 1.0 <= v <= 200.0:
                    formatted_price = f"${v:.2f}"
            elif isinstance(price_val.get("formatted"), str):
                m = re.search(r"\$\s*\d+(?:\.\d{2})?", price_val["formatted"])
                if m:
                    formatted_price = m.group(0).replace(" ", "")
        elif isinstance(price_val, (int, float)) and price_val > 0:
            v = float(price_val)
            if v >= 200 and v == int(v):
                v /= 100.0
            if 1.0 <= v <= 200.0:
                formatted_price = f"${v:.2f}"
        elif isinstance(price_val, str):
            m = re.search(r"\$?\s*(\d{1,3}(?:\.\d{2})?)", price_val)
            if m:
                v = float(m.group(1))
                if v >= 200 and "." not in m.group(1):
                    v /= 100.0
                if 1.0 <= v <= 200.0:
                    formatted_price = f"${v:.2f}"

        if not formatted_price:
            return
        seen.add(lower)
        items.append(f"{name} ({formatted_price})")

    def walk(node, depth: int = 0):
        if depth > 10 or len(items) >= 15:
            return
        if isinstance(node, dict):
            name = node.get("name") or node.get("title") or node.get("itemName") or node.get("dishName")
            price = (
                node.get("price")
                if node.get("price") is not None
                else (
                    node.get("priceMoney")
                    or node.get("price_money")
                    or node.get("formattedPrice")
                    or node.get("basePrice")
                    or (node["offers"].get("price") if isinstance(node.get("offers"), dict) else None)
                )
            )
            # Avoid picking up unrelated site objects unless they look like catalog/menu items
            if name and price is not None and not node.get("@context"):
                try_add(name, price)
            for v in node.values():
                if isinstance(v, (dict, list)):
                    walk(v, depth + 1)
        elif isinstance(node, list):
            for elem in node[:150]:
                if isinstance(elem, (dict, list)):
                    walk(elem, depth + 1)

    # 1. Check __NEXT_DATA__ and application/json scripts
    for script_body in re.findall(
        r'<script[^>]*(?:id=["\']__NEXT_DATA__["\']|type=["\']application/json["\'])[^>]*>(.*?)</script>',
        raw_html,
        flags=re.I | re.S,
    ):
        script_body = script_body.strip()
        if not script_body or len(script_body) > 900_000:
            continue
        try:
            data = json.loads(script_body)
            walk(data)
        except Exception:
            pass

    return items[:12] if len(items) >= 3 else []


def scrape_enhanced_html(raw_html: str) -> list[str]:
    """Combines JSON-LD, existing strict HTML parser, and embedded JSON extraction."""
    items = scrape_menu_items_from_html(raw_html)
    if len(items) >= 3:
        return items
    jsonld = extract_jsonld_menu_items(raw_html)
    if len(jsonld) >= 3:
        return jsonld[:12]
    embedded = extract_embedded_json_menu_items(raw_html)
    if len(embedded) >= 3:
        return embedded[:12]
    return []


# --- Menu Image Discovery (`menu_photo_urls`) ---
def extract_menu_image_urls(page_url: str, raw_html: str, is_menu_page: bool) -> list[str]:
    """Finds real menu image URLs embedded via <img> or linked via <a> on restaurant menu pages."""
    found: list[str] = []
    seen: set[str] = set()

    def consider_image(raw_src: str, context_text: str):
        if not raw_src or raw_src.startswith("data:"):
            return
        # Handle srcset ("url 1x, url2 2x") by taking first URL
        src = raw_src.split(",")[0].strip().split()[0].strip()
        full_url = urllib.parse.urljoin(page_url, src)
        if not full_url.startswith(("http://", "https://")):
            return
        lower_url = full_url.lower()
        lower_ctx = (context_text or "").lower()
        if any(bad in lower_url for bad in BAD_IMAGE_PATTERNS):
            return
        # Must look like a raster image URL or known image CDN
        is_raster = bool(
            re.search(r"\.(?:jpe?g|png|webp)(?:\?|$)", lower_url)
            or any(cdn in lower_url for cdn in ("wixstatic.com/media/", "squarespace-cdn.com/content/", "googleusercontent.com/", "cloudinary.com/"))
        )
        if not is_raster:
            return
        menu_signal = (
            "menu" in lower_url
            or "menu" in lower_ctx
            or (is_menu_page and any(k in lower_url or k in lower_ctx for k in ("dinner", "lunch", "breakfast", "brunch", "special", "price", "page-1", "page1", "food")))
        )
        if menu_signal and full_url not in seen:
            seen.add(full_url)
            found.append(full_url)

    # 1. <img> tags
    for tag in re.findall(r"<img\b[^>]+>", raw_html, flags=re.I):
        src_m = re.search(r'\b(?:data-src|data-lazy-src|src)=["\']([^"\']+)["\']', tag, flags=re.I)
        alt_m = re.search(r'\b(?:alt|title|class)=["\']([^"\']+)["\']', tag, flags=re.I)
        if src_m:
            consider_image(src_m.group(1), alt_m.group(1) if alt_m else "")

    # 2. Direct <a href="...menu...jpg/png/webp"> links
    for href, label in re.findall(r'<a[^>]+href=["\']([^"\']+)["\'][^>]*>(.*?)</a>', raw_html, flags=re.I | re.S):
        if re.search(r"\.(?:jpe?g|png|webp)(?:\?|$)", href, flags=re.I):
            clean_label = re.sub(r"<[^>]+>", " ", label)
            consider_image(href, clean_label)

    return found[:6]


# --- Candidate Link Finder (same-domain menus + PDFs + Toast/Square/Clover/etc. + Uber Eats URL detection) ---
def discover_menu_links(base_url: str, page_html: str) -> tuple[list[str], list[str], list[str], list[str]]:
    """
    Returns (same_domain_menu_urls, pdf_urls, ordering_platform_urls, ubereats_urls).
    """
    same_domain: list[str] = []
    pdfs: list[str] = []
    ordering: list[str] = []
    ubereats: list[str] = []
    seen: set[str] = set()

    base_host = urllib.parse.urlparse(base_url).netloc.lower().replace("www.", "")

    # Collect from <a> links and <iframe src>
    candidates: list[tuple[str, str]] = []
    for href, label in re.findall(r'<a[^>]+href=["\']([^"\']+)["\'][^>]*>(.*?)</a>', page_html, flags=re.I | re.S):
        candidates.append((href, re.sub(r"<[^>]+>", " ", label).strip().lower()))
    for src in re.findall(r'<iframe[^>]+src=["\']([^"\']+)["\']', page_html, flags=re.I):
        candidates.append((src, "iframe menu"))

    for href, clean_label in candidates:
        href = html.unescape(href).strip()
        if not href or href.startswith(("javascript:", "#", "mailto:", "tel:")):
            continue
        full_url = urllib.parse.urljoin(base_url, href)
        if full_url in seen or full_url == base_url:
            continue
        parsed = urllib.parse.urlparse(full_url)
        if parsed.scheme not in ("http", "https"):
            continue
        link_host = parsed.netloc.lower().replace("www.", "")
        lower_url = full_url.lower()

        if "ubereats.com" in link_host and "/store/" in lower_url:
            seen.add(full_url)
            ubereats.append(full_url)
            continue

        if any(skip in lower_url for skip in ("facebook.com", "instagram.com", "twitter.com", "x.com", "tiktok.com", "youtube.com", "linkedin.com", "gift", "career", "job", "privacy", "terms", "login", "account", "catering")):
            continue

        # Direct PDF menu links (any host)
        if lower_url.split("?")[0].endswith(".pdf"):
            if not any(skip in lower_url for skip in ("wine", "beer", "cocktail", "drink", "allergy", "nutrition", "career", "application")):
                seen.add(full_url)
                pdfs.append(full_url)
            continue

        # Known external ordering / menu platforms
        if any(dom in link_host for dom in ORDERING_DOMAINS):
            seen.add(full_url)
            ordering.append(full_url)
            continue

        # Same-domain menu or KW location subpages
        if link_host == base_host:
            if any(skip in lower_url for skip in ("wine", "booze", "drink", "kids", "cart", "checkout")):
                continue
            if any(k in lower_url or k in clean_label for k in ("all-day", "dinner", "lunch", "breakfast", "brunch", "food-menu", "main-menu", "our-menu", "menus", "menu", "order-online", "order")):
                seen.add(full_url)
                same_domain.append(full_url)
            elif any(k in lower_url or k in clean_label for k in ("waterloo", "kitchener")):
                seen.add(full_url)
                same_domain.append(full_url)

    return same_domain[:4], pdfs[:3], ordering[:3], ubereats[:2]


# --- Stage 1: Scrape Website + PDFs + External Ordering + Menu Images ---
def scrape_website_deep(start_url: str) -> dict:
    """
    Returns dict with keys: menu_items, menu_url, menu_photo_urls, ubereats_urls, source.
    """
    result = {
        "menu_items": [],
        "menu_url": None,
        "menu_photo_urls": [],
        "ubereats_urls": [],
        "source": None,
    }
    if not start_url or not start_url.startswith(("http://", "https://")):
        return result

    visited: set[str] = set()
    menu_photos: list[str] = []

    def add_menu_photos(urls: list[str]):
        for u in urls:
            if u not in menu_photos and len(menu_photos) < 6:
                menu_photos.append(u)

    def try_pdf(pdf_url: str) -> list[str]:
        if pdf_url in visited:
            return []
        visited.add(pdf_url)
        try:
            ctype, raw, _ = fetch_raw_url(pdf_url, max_bytes=5_000_000, timeout=12)
            if "pdf" in ctype or raw.lstrip().startswith(b"%PDF"):
                text = extract_text_from_pdf_bytes(raw)
                return extract_menu_items_from_plain_text(text)
        except Exception:
            pass
        return []

    def try_page(url: str, is_ordering: bool = False) -> tuple[list[str], str, str]:
        if url in visited:
            return [], "", ""
        visited.add(url)
        try:
            ctype, raw, final_url = fetch_raw_url(url, max_bytes=900_000, timeout=9)
            if "pdf" in ctype or raw.lstrip().startswith(b"%PDF"):
                text = extract_text_from_pdf_bytes(raw)
                return extract_menu_items_from_plain_text(text), "pdf", final_url
            if any(t in ctype for t in ("image/", "jpeg", "png", "webp")):
                add_menu_photos([final_url])
                return [], "image", final_url
            page_html = raw.decode("utf-8", errors="ignore")
            is_menu_pg = is_ordering or ("menu" in final_url.lower())
            add_menu_photos(extract_menu_image_urls(final_url, page_html, is_menu_pg))
            items = scrape_enhanced_html(page_html)
            return items, page_html, final_url
        except Exception:
            return [], "", ""

    # 1. Start URL
    items, home_payload, final_home = try_page(start_url)
    if items:
        result["menu_items"] = items
        result["menu_url"] = final_home or start_url
        result["source"] = "pdf" if home_payload == "pdf" else "website_html"
        result["menu_photo_urls"] = menu_photos
        return result

    if not home_payload or home_payload in ("pdf", "image"):
        result["menu_photo_urls"] = menu_photos
        return result

    same_domain, pdfs, ordering, ubereats = discover_menu_links(final_home or start_url, home_payload)
    result["ubereats_urls"].extend(ubereats)

    # 2. Try external ordering portals first (Toast/Square/Clover/Popmenu/GloriaFood often have clean menus)
    for ord_url in ordering:
        ord_items, ord_payload, ord_final = try_page(ord_url, is_ordering=True)
        if ord_items:
            result["menu_items"] = ord_items
            result["menu_url"] = ord_final or ord_url
            result["source"] = "ordering_platform"
            result["menu_photo_urls"] = menu_photos
            return result

    # 3. Try same-domain menu subpages (also collecting nested PDFs / ordering links / menu images)
    for sub_url in same_domain:
        sub_items, sub_payload, sub_final = try_page(sub_url)
        if sub_items:
            result["menu_items"] = sub_items
            result["menu_url"] = sub_final or sub_url
            result["source"] = "pdf" if sub_payload == "pdf" else "website_html"
            result["menu_photo_urls"] = menu_photos
            return result
        if sub_payload and sub_payload not in ("pdf", "image"):
            _, sub_pdfs, sub_ordering, sub_ue = discover_menu_links(sub_final or sub_url, sub_payload)
            for p in sub_pdfs:
                if p not in pdfs:
                    pdfs.append(p)
            for o in sub_ordering:
                if o not in ordering:
                    ordering.append(o)
            for u in sub_ue:
                if u not in result["ubereats_urls"]:
                    result["ubereats_urls"].append(u)

    # 4. Try any newly discovered ordering links from subpages
    for ord_url in ordering:
        if ord_url in visited:
            continue
        ord_items, _, ord_final = try_page(ord_url, is_ordering=True)
        if ord_items:
            result["menu_items"] = ord_items
            result["menu_url"] = ord_final or ord_url
            result["source"] = "ordering_platform"
            result["menu_photo_urls"] = menu_photos
            return result

    # 5. Try PDF menus
    for pdf_url in pdfs[:3]:
        pdf_items = try_pdf(pdf_url)
        if pdf_items:
            result["menu_items"] = pdf_items
            result["menu_url"] = pdf_url
            result["source"] = "pdf"
            result["menu_photo_urls"] = menu_photos
            return result
        if not result["menu_url"]:
            result["menu_url"] = pdf_url

    result["menu_photo_urls"] = menu_photos
    return result


# --- Stage 2: Google Places Details + Customer Review Dish Extraction ---
def fetch_google_place_with_reviews(api_key: str, name: str, address: str) -> dict | None:
    url = "https://places.googleapis.com/v1/places:searchText"
    headers = {
        "Content-Type": "application/json",
        "X-Goog-Api-Key": api_key,
        "X-Goog-FieldMask": (
            "places.id,places.displayName,places.formattedAddress,"
            "places.websiteUri,places.reviews,places.photos"
        ),
    }
    payload = {"textQuery": f"{name} {address}", "maxResultCount": 1}
    req = urllib.request.Request(url, data=json.dumps(payload).encode("utf-8"), headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=12) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            places = data.get("places") or []
            return places[0] if places else None
    except Exception:
        return None


def _canonical_dish_key(dish: str) -> str:
    """Singularizes words lightly so 'Egg Benedict' deduplicates against 'Eggs Benedict'."""
    words = re.findall(r"[a-z]+", dish.lower())
    norm = []
    for w in words:
        if len(w) > 3 and w.endswith("es") and not w.endswith(("ches", "shes", "sses", "xes")):
            norm.append(w[:-1])
        elif len(w) > 3 and w.endswith("s") and not w.endswith("ss"):
            norm.append(w[:-1])
        else:
            norm.append(w)
    return " ".join(norm)


def extract_dishes_from_reviews(reviews: list[dict]) -> list[str]:
    """
    Extracts real dishes explicitly mentioned by customers in positive (4-5 star)
    Google Places reviews. Combines iconic dish matching + strict culinary-modifier
    + food-noun phrase extraction to prevent negative/noisy review phrases.
    """
    if not reviews:
        return []

    # Only trust positive reviews (4 or 5 stars) so complaints never pollute menu items
    all_texts = [
        (rev.get("text") or {}).get("text", "")
        for rev in reviews
        if isinstance(rev, dict) and (rev.get("rating") or 0) >= 4
    ]
    full_text = "\n".join(t for t in all_texts if t)
    if not full_text:
        return []

    found: list[str] = []
    seen_canon: set[str] = set()

    def add_dish(dish: str):
        cleaned = re.sub(r"\s+", " ", dish).strip(" -–•|:*#.,")
        key = cleaned.lower()
        canon = _canonical_dish_key(cleaned)
        if not cleaned or not canon or key in GENERIC_SINGLE_NOUNS or canon in seen_canon:
            return
        # Avoid adding a duplicate/substring variant (e.g., "Egg Benedict" vs "Eggs Benedict")
        if any(canon in existing or existing in canon for existing in seen_canon):
            return
        seen_canon.add(canon)
        found.append(cleaned.title())

    # 1. Iconic multi-word dishes (highest precision)
    lower_full = full_text.lower()
    for dish in ICONIC_DISHES:
        if re.search(rf"\b{re.escape(dish)}\b", lower_full):
            add_dish(dish)
        if len(found) >= 8:
            break

    # 2. Strict [Culinary Modifier(s)] + [Food Noun] phrases (e.g., "Spicy Miso Ramen", "Sesame Bagel")
    phrase_re = re.compile(
        rf"\b([A-Za-z][a-z']+(?:\s+[A-Za-z][a-z']+){{0,1}})\s+({FOOD_NOUNS_RE})\b",
        flags=re.I,
    )
    for text in all_texts:
        for mod_part, noun_part in phrase_re.findall(text):
            mods = mod_part.strip().split()
            # Strip any leading words that aren't recognized culinary modifiers
            while mods and mods[0].lower() not in CULINARY_MODIFIERS:
                mods.pop(0)
            if not mods:
                continue
            # Every modifier before the food noun MUST be a culinary modifier
            if not all(w.lower() in CULINARY_MODIFIERS for w in mods):
                continue
            add_dish(f"{' '.join(mods)} {noun_part.strip()}")
            if len(found) >= 8:
                break

    return found[:8]


# --- Stage 4: Supabase Sync ---
def check_menu_photo_column(supabase_url: str, service_key: str) -> bool:
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,menu_photo_urls&limit=1"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
    }
    req = urllib.request.Request(endpoint, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            return resp.status == 200
    except Exception:
        return False


def sync_to_supabase(restaurants: list[dict], updated_keys: set[tuple[str, str]] | None = None):
    env = load_env_vars()
    supabase_url = os.getenv("SUPABASE_URL") or env.get("supabase-url")
    service_key = (
        os.getenv("SUPABASE_SERVICE_ROLE_KEY")
        or env.get("supabase-service-role-key")
        or env.get("supabase-key")
    )
    if not supabase_url or not service_key:
        print("[!] Missing Supabase credentials in .env; skipping Supabase sync.")
        return

    if not check_supabase_menu_columns(supabase_url, service_key):
        print("[!] Supabase `locations` is missing `photo_urls`, `menu_items`, or `menu_url`.")
        return

    has_menu_photo_col = check_menu_photo_column(supabase_url, service_key)
    if not has_menu_photo_col:
        print("\n[!] Note: Column `menu_photo_urls` does not exist on Supabase `public.locations` yet.")
        print("    Run `~Scripts/add_menu_photo_urls.sql` in Supabase SQL Editor, then run:")
        print("      python ~Scripts/enrich_missing_menus.py --sync-only")
        print("    Continuing sync for `menu_items`, `photo_urls`, and `menu_url` now...\n")

    db_rows = fetch_supabase_locations(supabase_url, service_key)
    row_by_key = {norm_key(r.get("name", ""), r.get("address", "")): r["id"] for r in db_rows}

    tasks = []
    for item in restaurants:
        nk = norm_key(item.get("name", ""), item.get("address", ""))
        if updated_keys is not None and nk not in updated_keys:
            continue
        row_id = row_by_key.get(nk)
        if not row_id:
            continue
        payload = {
            "menu_items": item.get("menu_items"),
            "photo_urls": item.get("photo_urls") or [],
            "menu_url": item.get("menu_url"),
        }
        if has_menu_photo_col:
            payload["menu_photo_urls"] = item.get("menu_photo_urls") or []
        tasks.append((row_id, payload))

    if not tasks:
        print("No Supabase rows needed syncing.")
        return

    print(f"Syncing {len(tasks)} restaurants to Supabase `public.locations`...")
    updated = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as executor:
        futures = [
            executor.submit(patch_supabase_location, supabase_url, service_key, row_id, payload)
            for row_id, payload in tasks
        ]
        for fut in concurrent.futures.as_completed(futures):
            try:
                if fut.result() in (200, 204):
                    updated += 1
            except Exception as e:
                print(f"   [!] Patch error: {e}")

    print(f"[SUCCESS] Synced {updated}/{len(tasks)} restaurants to Supabase!")


def is_review_extracted_menu(menu_items) -> bool:
    """
    Official Uber Eats / website HTML / PDF menus carry explicit prices like `($12.99)`.
    Review-extracted dish lists have no dollar signs on any item.
    """
    if not isinstance(menu_items, list) or not menu_items:
        return False
    return not any("$" in str(item) for item in menu_items)


def main():
    parser = argparse.ArgumentParser(description="Free ($0) menu & menu-photo enrichment for missing KW restaurants.")
    parser.add_argument("--dry-run", action="store_true", help="Preview newly enriched restaurants without saving or syncing.")
    parser.add_argument("--skip-google", action="store_true", help="Skip Stage 2 Google Places review/website lookups.")
    parser.add_argument("--sync-only", action="store_true", help="Only sync existing kw_restaurants.json menu fields to Supabase.")
    parser.add_argument("--clean-reviews", action="store_true", help="Re-extract & tighten all unpriced (review-based) menu_items using 4-5 star reviews + strict culinary modifiers.")
    args = parser.parse_args()

    script_dir = os.path.dirname(__file__)
    json_path = os.path.join(script_dir, "kw_restaurants.json")

    with open(json_path, "r", encoding="utf-8") as f:
        restaurants = json.load(f)

    if args.sync_only:
        sync_to_supabase(restaurants, updated_keys=None)
        return

    if args.clean_reviews:
        api_key = load_google_key()
        review_indices = [i for i, r in enumerate(restaurants) if is_review_extracted_menu(r.get("menu_items"))]
        print(f"Loaded {len(restaurants)} restaurants. Found {len(review_indices)} with review-extracted (unpriced) menu_items.")
        print("Re-extracting strictly from 4-5 star Google reviews + culinary modifier whitelist...\n")

        def clean_one(idx: int):
            item = restaurants[idx]
            place = fetch_google_place_with_reviews(api_key, item.get("name", ""), item.get("address", ""))
            if not place:
                return idx, None
            return idx, extract_dishes_from_reviews(place.get("reviews") or [])

        changed_keys: set[tuple[str, str]] = set()
        kept = 0
        tightened = 0
        cleared = 0
        diff_examples: list[tuple[str, list[str], list[str] | None]] = []

        with concurrent.futures.ThreadPoolExecutor(max_workers=8) as executor:
            for idx, fresh_dishes in executor.map(clean_one, review_indices):
                item = restaurants[idx]
                old_items = list(item.get("menu_items") or [])
                if fresh_dishes is None:
                    # Fallback local filter if Google API lookup failed
                    fresh_dishes = [
                        d for d in old_items
                        if d.lower() in ICONIC_DISHES
                        or all(w.lower() in CULINARY_MODIFIERS for w in d.split()[:-1])
                    ]
                new_items = fresh_dishes if len(fresh_dishes) >= 2 else None
                if new_items == old_items:
                    kept += 1
                    continue
                if new_items is None:
                    cleared += 1
                else:
                    tightened += 1
                if len(diff_examples) < 15:
                    diff_examples.append((item["name"], old_items, new_items))
                item["menu_items"] = new_items
                changed_keys.add(norm_key(item.get("name", ""), item.get("address", "")))

        after_menus = sum(1 for r in restaurants if r.get("menu_items"))
        print("Review Cleanup Summary:")
        print(f"   - Unchanged (already clean):  {kept}")
        print(f"   - Tightened / cleaned:        {tightened}")
        print(f"   - Cleared (< 2 clean dishes): {cleared}")
        print(f"   - Total with menu_items now:  {after_menus}/{len(restaurants)}")
        if diff_examples:
            print("\nSample before -> after changes:")
            for name, old_list, new_list in diff_examples:
                print(f"   • {name}")
                print(f"       before: {old_list}")
                print(f"       after:  {new_list}")

        if args.dry_run:
            print("\n[DRY RUN] No files or Supabase rows were modified.")
            return

        with open(json_path, "w", encoding="utf-8") as f:
            json.dump(restaurants, f, indent=2)
        print(f"\nSaved cleaned dataset to {json_path}.")

        if changed_keys:
            sync_to_supabase(restaurants, updated_keys=changed_keys)
        else:
            print("No rows changed; Supabase is already up to date.")
        return

    before_menus = sum(1 for r in restaurants if r.get("menu_items"))
    before_menu_photos = sum(1 for r in restaurants if r.get("menu_photo_urls"))
    missing_indices = [i for i, r in enumerate(restaurants) if not r.get("menu_items")]

    pdf_backend = detect_pdf_backend()
    print(f"Loaded {len(restaurants)} restaurants ({before_menus} have menu_items, {len(missing_indices)} missing).")
    print(f"PDF text backend: {pdf_backend}" + (" (tip: `pip install pypdf` improves PDF menu parsing)" if pdf_backend == "stdlib-fallback" else ""))
    print()

    updated_keys: set[tuple[str, str]] = set()
    source_counts = {
        "website_html": 0,
        "ordering_platform": 0,
        "pdf": 0,
        "google_reviews": 0,
        "kw_branch_propagation": 0,
    }
    discovered_ubereats_urls: list[tuple[str, str]] = []
    menu_photos_added = 0
    extra_food_photos_added = 0

    # --- Stage 1: Website + Ordering Portals + PDF + Menu Images ---
    stage1_targets = [i for i in missing_indices if restaurants[i].get("menu_url")]
    print(f"1. Deep-scraping {len(stage1_targets)} websites (HTML, Toast/Square/Clover/Popmenu, PDFs, menu images)...")

    def run_stage1(idx: int):
        url = restaurants[idx].get("menu_url")
        return idx, scrape_website_deep(url)

    with concurrent.futures.ThreadPoolExecutor(max_workers=14) as executor:
        for idx, res in executor.map(run_stage1, stage1_targets):
            item = restaurants[idx]
            changed = False
            if res["menu_items"]:
                item["menu_items"] = res["menu_items"]
                if res["menu_url"]:
                    item["menu_url"] = res["menu_url"]
                source_counts[res["source"] or "website_html"] += 1
                changed = True
            elif res["menu_url"] and not item.get("menu_url"):
                item["menu_url"] = res["menu_url"]
                changed = True

            if res["menu_photo_urls"]:
                existing_mp = item.get("menu_photo_urls") or []
                merged_mp = list(dict.fromkeys(existing_mp + res["menu_photo_urls"]))[:6]
                if merged_mp != existing_mp:
                    item["menu_photo_urls"] = merged_mp
                    menu_photos_added += 1
                    changed = True

            if res["ubereats_urls"]:
                discovered_ubereats_urls.append((item["name"], res["ubereats_urls"][0]))

            if changed:
                updated_keys.add(norm_key(item.get("name", ""), item.get("address", "")))

    still_missing_after_s1 = [i for i in missing_indices if not restaurants[i].get("menu_items")]
    print(
        f"   Stage 1 populated {len(missing_indices) - len(still_missing_after_s1)} menus "
        f"(HTML={source_counts['website_html']}, ordering={source_counts['ordering_platform']}, "
        f"PDF={source_counts['pdf']}), {menu_photos_added} with menu photos.\n"
    )

    # --- Stage 2: Google Places Reviews + Missing Websites + Extra Photos ---
    if not args.skip_google and still_missing_after_s1:
        try:
            api_key = load_google_key()
        except Exception as e:
            print(f"2. Skipping Google Places stage ({e}).\n")
            api_key = None

        if api_key:
            print(f"2. Querying Google Places reviews & websites for {len(still_missing_after_s1)} remaining restaurants...")

            def run_stage2(idx: int):
                item = restaurants[idx]
                place = fetch_google_place_with_reviews(api_key, item.get("name", ""), item.get("address", ""))
                if not place:
                    return idx, None, None, []

                deep_res = None
                website = place.get("websiteUri")
                if website and website != item.get("menu_url"):
                    deep_res = scrape_website_deep(website)

                review_dishes = []
                if not (deep_res and deep_res.get("menu_items")):
                    review_dishes = extract_dishes_from_reviews(place.get("reviews") or [])

                # Resolve extra food photos if restaurant has < 3
                extra_photos = []
                if len(item.get("photo_urls") or []) < 3:
                    for p in (place.get("photos") or [])[:3]:
                        pname = p.get("name")
                        if pname:
                            u = resolve_photo_with_retry(api_key, pname)
                            if u:
                                extra_photos.append(u)

                return idx, place, deep_res, (review_dishes, extra_photos)

            with concurrent.futures.ThreadPoolExecutor(max_workers=8) as executor:
                for idx, place, deep_res, extras in executor.map(run_stage2, still_missing_after_s1):
                    if not place:
                        continue
                    review_dishes, extra_photos = extras
                    item = restaurants[idx]
                    changed = False

                    if deep_res and deep_res["menu_items"]:
                        item["menu_items"] = deep_res["menu_items"]
                        if deep_res["menu_url"]:
                            item["menu_url"] = deep_res["menu_url"]
                        source_counts[deep_res["source"] or "website_html"] += 1
                        changed = True
                    elif len(review_dishes) >= 2:
                        item["menu_items"] = review_dishes
                        source_counts["google_reviews"] += 1
                        changed = True

                    if deep_res and deep_res["menu_photo_urls"]:
                        existing_mp = item.get("menu_photo_urls") or []
                        merged_mp = list(dict.fromkeys(existing_mp + deep_res["menu_photo_urls"]))[:6]
                        if merged_mp != existing_mp:
                            item["menu_photo_urls"] = merged_mp
                            menu_photos_added += 1
                            changed = True

                    if deep_res and deep_res["ubereats_urls"]:
                        discovered_ubereats_urls.append((item["name"], deep_res["ubereats_urls"][0]))

                    if not item.get("menu_url") and place.get("websiteUri"):
                        item["menu_url"] = place["websiteUri"]
                        changed = True

                    if extra_photos:
                        existing_gallery = item.get("photo_urls") or []
                        hero = item.get("photo_url")
                        merged_gallery = []
                        for u in ([hero] + existing_gallery + extra_photos):
                            if u and u not in merged_gallery:
                                merged_gallery.append(u)
                        merged_gallery = merged_gallery[:6]
                        if merged_gallery != existing_gallery:
                            item["photo_urls"] = merged_gallery
                            extra_food_photos_added += 1
                            changed = True

                    if changed:
                        updated_keys.add(norm_key(item.get("name", ""), item.get("address", "")))

            print(f"   Stage 2 extracted {source_counts['google_reviews']} menus from Google reviews.\n")

    # --- Stage 3: Sibling KW Branch Propagation ---
    propagated_keys = propagate_within_kw_branches(restaurants)
    source_counts["kw_branch_propagation"] = len(propagated_keys)
    updated_keys.update(propagated_keys)

    # Ensure every restaurant has `menu_photo_urls` key initialized as list if present
    after_menus = sum(1 for r in restaurants if r.get("menu_items"))
    after_menu_photos = sum(1 for r in restaurants if r.get("menu_photo_urls"))
    covered_either = sum(1 for r in restaurants if r.get("menu_items") or r.get("menu_photo_urls"))
    still_missing = [r["name"] for r in restaurants if not r.get("menu_items")]
    missing_both = [r["name"] for r in restaurants if not r.get("menu_items") and not r.get("menu_photo_urls")]

    print("3. Free Enrichment Summary:")
    print(f"   - Website HTML / JSON-LD / JSON blobs: +{source_counts['website_html']}")
    print(f"   - External ordering portals:           +{source_counts['ordering_platform']}")
    print(f"   - PDF menus parsed:                    +{source_counts['pdf']}")
    print(f"   - Google Places review dishes:         +{source_counts['google_reviews']}")
    print(f"   - Sibling KW branch propagations:      +{source_counts['kw_branch_propagation']}")
    print(f"   - Restaurants with menu_items:         {before_menus} -> {after_menus} (+{after_menus - before_menus})")
    print(f"   - Restaurants with menu_photo_urls:    {before_menu_photos} -> {after_menu_photos} (+{after_menu_photos - before_menu_photos})")
    print(f"   - Covered by menu_items OR menu_photo: {covered_either}/{len(restaurants)}")
    print(f"   - Extra food photos resolved:          {extra_food_photos_added}")
    print(f"   - Still missing menu_items:            {len(still_missing)}")
    print(f"   - Still missing BOTH items & photos:   {len(missing_both)}")
    if missing_both:
        preview = ", ".join(missing_both[:12])
        suffix = f" ... (+{len(missing_both) - 12} more)" if len(missing_both) > 12 else ""
        print(f"     Examples: {preview}{suffix}")
    if discovered_ubereats_urls:
        print(f"   - Bonus: Discovered {len(discovered_ubereats_urls)} direct Uber Eats links on unmatched websites.")

    if args.dry_run:
        print("\n[DRY RUN] No files or Supabase rows were modified.")
        return

    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(restaurants, f, indent=2)
    print(f"\nSaved updated dataset to {json_path}.")

    if updated_keys:
        sync_to_supabase(restaurants, updated_keys=updated_keys)


if __name__ == "__main__":
    main()
