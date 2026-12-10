# AI-generated: written with Gemini (Gemini CLI / Antigravity) and reviewed by Josh.
# The requirements and plan are in ~Documentation/genai/menu-collection/.
"""
Free ($0) full-catalog menu photo collector, PDF-to-WebP renderer, and cleaner for
all KW restaurants in `~Scripts/kw_restaurants.json`.

Unlike `enrich_missing_menus.py` (which only scanned restaurants missing `menu_items`),
this script scans ALL 450 restaurants and focuses specifically on high-quality,
verified visual menu images (`menu_photo_urls`):

  Stage 0 — Clean & Audit Existing `menu_photo_urls`
      * Strips HTML entities (`&amp;`), removes known false positives (Wix UI assets,
        promo/mega-menu banners, logos, icons), and verifies live image dimensions.
  Stage 1 — Full-Catalog Website & Subpage Discovery (ALL 450 restaurants)
      * Crawls `menu_url`, `/menu` subpages, root domain fallback (for store-locator
        URLs), `<iframe src>`, `<embed>`, `<object>`, JSON-escaped `.pdf` URLs,
        Google Drive / Dropbox links, `<picture><source srcset>`, lightbox `<a>` links,
        and CSS `background-image` URLs.
      * Never early-exits when text `menu_items` are found; deduplicates HTTP fetches
        across chain branches sharing the same URL.
  Stage 2 — PDF Menu Rendering -> WebP -> Supabase Storage (`menu-photos` bucket)
      * Downloads discovered food-menu PDFs, filters out non-menu PDFs (allergen,
        nutrition, wine-only, flyers, accessibility/policy docs), renders up to 4 crisp
        WebP pages per restaurant via PyMuPDF (`pymupdf`) + Pillow, and uploads them
        idempotently to Supabase Storage (`menu-photos` public bucket).
  Stage 3 — Direct Menu Image Verification & Resolution Deduplication
      * Validates candidate website menu images for HTTP 200, real image bytes,
        readable resolution (>= 320px min side, >= 480px max side), and sensible
        menu aspect ratio (supports tall scrolling menus, rejects thin hero strips).
      * Deduplicates CMS-resized variants (Drupal styles, WordPress sizes) keeping
        the highest-resolution version.
  Stage 4 — Sibling KW Chain Propagation
      * Shares verified `menu_photo_urls` across sibling KW branches of the same brand.
  Stage 5 — Save `kw_restaurants.json` & Sync `menu_photo_urls` to Supabase

Usage:
  python ~Scripts/collect_menu_photos.py --dry-run
  python ~Scripts/collect_menu_photos.py
  python ~Scripts/collect_menu_photos.py --limit 30 --dry-run
  python ~Scripts/collect_menu_photos.py --sync-only
  python ~Scripts/collect_menu_photos.py --skip-pdfs
"""

import argparse
import concurrent.futures
import hashlib
import html
import io
import json
import os
import re
import ssl
import threading
import urllib.error
import urllib.parse
import urllib.request
from urllib.parse import urlparse

from collect_apify_menus import normalize_name, strip_location_suffix
from collect_data import norm_key
from collect_menus import fetch_supabase_locations, patch_supabase_location
from enrich_missing_menus import check_menu_photo_column
from enrich_restaurants import load_env_vars

try:
    import pymupdf
    pymupdf.TOOLS.mupdf_display_errors(False)
except ImportError:
    pymupdf = None

try:
    from PIL import Image
except ImportError:
    Image = None


BUCKET_NAME = "menu-photos"
MAX_PHOTOS_PER_RESTAURANT = 6
MAX_PDF_PAGES_PER_RESTAURANT = 4
PDF_RENDER_TARGET_WIDTH = 1350
WEBP_QUALITY = 82

USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
)

# Hosts that never serve direct HTML/PDF menus via plain HTTP
SKIP_CRAWL_HOSTS = (
    "ubereats.com",
    "doordash.com",
    "skipthedishes.com",
    "instagram.com",
    "facebook.com",
    "fb.com",
    "twitter.com",
    "x.com",
    "tiktok.com",
    "youtube.com",
    "linkedin.com",
    "yelp.com",
    "yelp.ca",
    "tripadvisor.com",
    "tripadvisor.ca",
    "google.com",
    "goo.gl",
    "maps.app.goo.gl",
)

# Known false-positive image URL/context patterns (UI icons, mega-menus, heroes, banners, promos)
BAD_IMAGE_PATTERNS = (
    "static.parastorage.com/services/restaurant-menus-showcase",
    "static.parastorage.com/services/wix-",
    "menu-images-static.skipthedishes.com",
    "mega_menu", "mega-menu", "megamenu",
    "hero_", "hero-", "home-page", "home_page", "landing-page", "landing_page",
    "/banners/", "/banner/", "banner-bg", "banner_bg", "homepage",
    "_mobile", "-mobile", "_desktop", "-desktop", "_horizental", "_horizontal", "-horizontal",
    "slider", "carousel", "slide-", "thumbnail", "thumb-",
    "logo", "icon", "favicon", "avatar", "sprite", "pixel", "spacer", "1x1",
    "blank", "transparent", "placeholder", "spinner", "loading", "wp-emoji",
    "facebook", "instagram", "twitter", "tiktok", "yelp", "tripadvisor",
    "google-play", "app-store", "badge", "award", "arrow",
    "close", "search", "cart", "star", "rating", ".svg", ".ico", ".gif",
    "rewards", "loyalty", "promo", "gift-card", "giftcard", "gift_card", "flyer",
    "holiday-dinner", "holiday_dinner", "christmas-dinner", "christmas_dinner",
    "newsletter", "subscribe", "career", "hiring", "franchise", "catering-banner",
    "top-restaurants", "blog", "author", "team", "staff", "owner", "chef-portrait",
    "background", "pattern", "divider", "separator",
    "accessibility", "aoda", "covid", "qr-code", "qrcode", "qr_code",
    "ubereats", "doordash", "skipthedishes", "skip-the-dishes", "grubhub",
    "deliveroo", "fantuan", "ritual-logo", "order-now-btn", "button",
    "hamburger-menu", "menu-icon", "menu_icon", "menu-btn", "menu_btn",
    "menu-toggle", "mobile-menu", "nav-menu", "footer-menu", "header-menu",
)

# PDF URL / filename patterns to reject (non-food / compliance / drink-only / grocery flyer docs)
BAD_PDF_PATTERNS = (
    "allergen", "allergy", "allergies", "nutrition", "nutritional", "calorie", "calories",
    "career", "application", "employment", "job", "hiring", "resume",
    "privacy", "terms", "policy", "waiver", "accessibility", "aoda", "compliance",
    "franchise", "investor", "annual-report", "brochure", "press-kit", "media-kit",
    "gift-card", "giftcard", "coupon", "voucher", "contract", "agreement", "flyer",
    "wine-list", "winelist", "wine_list", "beer-list", "beerlist", "beer_list",
    "cocktail", "cocktails", "drink-menu", "drinks-menu", "beverage-menu", "beverages",
    "liquor", "spirits", "bottle-list", "tap-list", "draft-list", "catering-package",
    "banquet", "private-event", "event-package", "wedding", "kids-menu", "kids_menu",
    "gluten-free-guide", "ingredient-list", "ingredients",
)

GOOD_PDF_URL_KEYWORDS = (
    "menu", "food", "dinner", "lunch", "breakfast", "brunch", "takeout",
    "take-out", "dine-in", "dinein", "all-day", "allday", "main", "specials",
    "togo", "to-go", "eat", "kitchen",
)

BAD_PDF_TEXT_MARKERS = (
    "accessibility for ontarians with disabilities",
    "aoda",
    "nutrition facts",
    "allergen guide",
    "allergen chart",
    "allergen information",
    "employment application",
    "privacy policy",
    "terms and conditions",
    "franchise disclosure",
    "weekly flyer",
)

MENU_TEXT_PRICE_RE = re.compile(r"(?:\$\s*\d{1,3}(?:\.\d{2})?|\b\d{1,2}\.\d{2}\b)")

# Strict separator-bounded menu-page pattern (avoids matching "homepage1" or "dinnerspage-1024")
EXPLICIT_PAGE_RE = re.compile(
    r"(?:^|[-_/%\s])(?:menu[-_ %]*(?:page|pg)?|binder\d*[-_ %]*page|page|pg)[-_ %]*0*\d{1,2}(?:[-_.%\s]|$)",
    flags=re.I,
)

# Strong menu-image keywords (URL path / filename / alt / link label)
STRONG_MENU_IMG_KEYWORDS = (
    "menu_page", "menu-page", "menupage", "menu_pg", "menu-pg",
    "menu_breakfast", "menu-breakfast", "breakfast-menu", "breakfast_menu",
    "menu_lunch", "menu-lunch", "lunch-menu", "lunch_menu",
    "menu_dinner", "menu-dinner", "dinner-menu", "dinner_menu",
    "menu_brunch", "menu-brunch", "brunch-menu", "brunch_menu",
    "takeout-menu", "takeout_menu", "take-out-menu", "takeout%20menu",
    "food-menu", "food_menu", "main-menu", "main_menu", "full-menu", "full_menu",
    "dine-in-menu", "dine_in_menu", "all-day-menu", "specials-menu",
    "drink-menu", "drinks-menu", "menu-drinks", "menu-food", "dessert-menu", "dessert_menu",
    "price-list", "pricelist", "price_list", "menu-board", "menuboard", "menu_board",
    "menu-sheet", "menu_sheet", "menu-card", "menu_card", "menu-section", "menu_section",
    "menu%20page", "menu-202", "menu_202", "menu%20202", "mejoyimg-menu",
)

MENU_PAGE_IMG_KEYWORDS = (
    "menu", "breakfast", "lunch", "dinner", "brunch", "takeout", "specials",
    "pricelist", "price-list", "platter", "combo", "entree", "appetizer",
)

SUBPAGE_MENU_KEYWORDS = (
    "food-menu", "main-menu", "our-menu", "full-menu", "dinner-menu", "lunch-menu",
    "breakfast-menu", "brunch-menu", "takeout-menu", "dine-in", "all-day",
    "menus", "menu", "food", "dinner", "lunch", "breakfast", "brunch",
    "takeout", "take-out", "specials", "waterloo", "kitchener",
)

SUBPAGE_SKIP_KEYWORDS = (
    "wine", "beer", "cocktail", "booze", "liquor", "kids",
    "cart", "checkout", "login", "account", "register", "signup",
    "gift", "career", "job", "privacy", "terms", "policy", "contact",
    "about", "reservation", "book-a-table", "opentable", "resy",
    "catering", "event", "wedding", "private-dining", "blog", "news",
    "press", "gallery", "photo", "review", "faq", "franchise", "merch", "shop",
)

IMAGE_CDN_HINTS = (
    "wixstatic.com/media/",
    "squarespace-cdn.com/content/",
    "googleusercontent.com/",
    "cloudinary.com/",
    "cloudfront.net/",
    "cdn.shopify.com/s/files/",
    "/cdn/shop/files/",
    "images.unoapp.com/",
    "wp-content/uploads/",
    "uploads-ssl.webflow.com/",
    "cdn.prod.website-files.com/",
    "static.menujoys.com/",
)

# Thread-safe in-memory caches so chain branches sharing a URL aren't re-fetched
_CACHE_LOCK = threading.Lock()
_CRAWL_CACHE: dict[str, dict] = {}
_PDF_RENDER_CACHE: dict[str, list[str]] = {}
_IMG_VALID_CACHE: dict[str, tuple[bool, int]] = {}


def make_ssl_context() -> ssl.SSLContext:
    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    return ctx


def fetch_raw_url(
    url: str,
    max_bytes: int = 2_000_000,
    timeout: int = 10,
    referer: str | None = None,
) -> tuple[str, bytes, str]:
    """Fetches URL bytes; retries once with relaxed SSL if a local site has an expired cert."""
    headers = {
        "User-Agent": USER_AGENT,
        "Accept": "text/html,application/xhtml+xml,application/pdf,image/webp,image/png,image/jpeg,*/*;q=0.8",
        "Accept-Language": "en-CA,en;q=0.9",
    }
    if referer:
        headers["Referer"] = referer
    req = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            ctype = (resp.headers.get("Content-Type") or "").lower()
            final_url = resp.geturl() or url
            return ctype, resp.read(max_bytes), final_url
    except urllib.error.URLError as e:
        if isinstance(e.reason, ssl.SSLError) or "CERTIFICATE_VERIFY_FAILED" in str(e):
            with urllib.request.urlopen(req, timeout=timeout, context=make_ssl_context()) as resp:
                ctype = (resp.headers.get("Content-Type") or "").lower()
                final_url = resp.geturl() or url
                return ctype, resp.read(max_bytes), final_url
        raise


def clean_url(url: str) -> str:
    """Unescapes HTML entities and strips whitespace/fragments."""
    if not url:
        return ""
    u = html.unescape(url).strip()
    if "#" in u:
        u = u.split("#", 1)[0]
    return u


def canonical_image_key(url: str) -> str:
    """
    Normalizes CMS-resized duplicate URLs (Drupal /styles/.../public/foo.jpg,
    WordPress foo-1024x768.jpg / foo-scaled.jpg, Wix /v1/fill/...) to a single dedup key.
    """
    parsed = urlparse(url.lower())
    path = parsed.path
    # Wix media ID
    m_wix = re.search(r"/media/([a-z0-9_]+~mv2\.[a-z]+)", path)
    if m_wix:
        return f"wix:{m_wix.group(1)}"
    # Strip Drupal image style prefix
    path = re.sub(r"/styles/[^/]+/public/", "/", path)
    fname = path.rsplit("/", 1)[-1]
    # Strip WordPress size suffix (-1024x768, -scaled)
    fname = re.sub(r"(?:-\d+x\d+|-scaled)(?=\.[a-z]+$)", "", fname)
    return f"{parsed.netloc}:{fname}"


def is_bad_image_url(url: str, context: str = "") -> bool:
    lu = (url or "").lower()
    lc = (context or "").lower()
    if not lu.startswith(("http://", "https://")):
        return True
    if any(bad in lu for bad in BAD_IMAGE_PATTERNS):
        return True
    for ctx_bad in (
        "mega menu", "mega-menu", "hamburger", "nav menu", "mobile menu",
        "logo", "icon", "favicon", "reward", "gift card", "promo", "banner", "hero",
    ):
        if ctx_bad in lc:
            return True
    return False


def is_bad_pdf_url(url: str, label: str = "") -> bool:
    lu = (url or "").lower()
    ll = (label or "").lower()
    return any(bad in lu or bad in ll for bad in BAD_PDF_PATTERNS)


def normalize_cloud_pdf_url(url: str) -> str | None:
    """Converts shareable Google Drive / Dropbox PDF links to direct download URLs."""
    u = clean_url(url)
    m = re.search(r"drive\.google\.com/file/d/([A-Za-z0-9_-]{15,})", u)
    if m:
        return f"https://drive.google.com/uc?export=download&id={m.group(1)}"
    m2 = re.search(r"drive\.google\.com/open\?id=([A-Za-z0-9_-]{15,})", u)
    if m2:
        return f"https://drive.google.com/uc?export=download&id={m2.group(1)}"
    if "dropbox.com/" in u.lower() and ".pdf" in u.lower():
        if "dl=0" in u:
            return u.replace("dl=0", "dl=1")
        sep = "&" if "?" in u else "?"
        return f"{u}{sep}dl=1" if "dl=1" not in u else u
    return None


def pick_largest_srcset_url(srcset: str) -> str:
    """Given an HTML srcset string, returns the highest-resolution candidate URL."""
    best_url = ""
    best_score = -1.0
    for part in srcset.split(","):
        tokens = part.strip().split()
        if not tokens:
            continue
        cand_url = tokens[0].strip()
        score = 0.0
        if len(tokens) > 1:
            desc = tokens[1].lower()
            m_w = re.match(r"^(\d+)w$", desc)
            m_x = re.match(r"^(\d+(?:\.\d+)?)x$", desc)
            if m_w:
                score = float(m_w.group(1))
            elif m_x:
                score = float(m_x.group(1)) * 1000.0
        if score >= best_score:
            best_score = score
            best_url = cand_url
    return best_url


def is_raster_image_url(url: str) -> bool:
    lu = url.lower()
    path_only = lu.split("?", 1)[0]
    if re.search(r"\.(?:jpe?g|png|webp|avif)$", path_only):
        return True
    return any(cdn in lu for cdn in IMAGE_CDN_HINTS)


def score_menu_image_candidate(url: str, context: str, is_menu_page: bool, from_lightbox_link: bool) -> int:
    """
    Scores how likely an image URL is an actual menu page/board photo (vs a random site photo).
    Returns 0 to reject, or a positive integer priority score.
    """
    if is_bad_image_url(url, context):
        return 0
    if not is_raster_image_url(url):
        return 0

    lu = url.lower()
    lc = (context or "").lower()
    filename = urlparse(lu).path.rsplit("/", 1)[-1]
    combined = f"{lu} {lc}"

    # Highest confidence: explicit menu-page / meal-menu filename or alt
    if any(k in combined for k in STRONG_MENU_IMG_KEYWORDS):
        return 10

    # Strict numbered menu/binder page filename (e.g. Binder1_Page_03.jpg, Menu-1.jpg, page-2.png)
    if EXPLICIT_PAGE_RE.search(filename):
        return 9

    # "menu" directly in the image filename (not just a /menu/ parent folder!)
    if "menu" in filename:
        return 8

    # Direct <a href="...jpg/png"> lightbox link on a menu page with menu keyword in label or filename
    if from_lightbox_link and is_menu_page:
        if any(k in f"{filename} {lc}" for k in MENU_PAGE_IMG_KEYWORDS):
            return 7

    # Alt/title explicitly says "menu" (avoid generic CSS classes or "menu item")
    if re.search(r"\b(?:our|full|food|dinner|lunch|breakfast|brunch|takeout|dine[\s-]?in|main|specials?)?\s*menu\b", lc):
        if not any(x in lc for x in ("menu-item", "menu_item", "menuitem", "menu item")):
            return 6

    # On a dedicated /menu page, accept filenames clearly indicating menu sheets/sections
    if is_menu_page and re.search(
        r"(?:^|[-_/])(?:menu|front|back|takeout|pricelist)(?:[-_.\d]|$)",
        filename,
    ):
        return 5

    return 0


def extract_menu_image_candidates(page_url: str, raw_html: str, is_menu_page: bool) -> list[tuple[int, str]]:
    """
    Extracts scored menu image candidates from <img>, <picture><source>,
    direct image <a href>, and inline CSS background-image styles.
    """
    scored: dict[str, int] = {}

    def consider(raw_src: str, context: str, is_srcset: bool = False, from_link: bool = False):
        if not raw_src or raw_src.startswith("data:"):
            return
        src = pick_largest_srcset_url(raw_src) if is_srcset else raw_src.strip()
        src = clean_url(src)
        if not src:
            return
        full_url = clean_url(urllib.parse.urljoin(page_url, src))
        score = score_menu_image_candidate(full_url, context, is_menu_page, from_link)
        if score > 0:
            prev = scored.get(full_url, 0)
            if score > prev:
                scored[full_url] = score

    # 1. <img> tags (prefer largest srcset / data-full-url / data-large-file / data-src / src)
    for tag in re.findall(r"<img\b[^>]+>", raw_html, flags=re.I):
        alt_m = re.search(r'\b(?:alt|title)=["\']([^"\']+)["\']', tag, flags=re.I)
        ctx = alt_m.group(1) if alt_m else ""

        srcset_m = re.search(r'\b(?:data-srcset|srcset)=["\']([^"\']+)["\']', tag, flags=re.I)
        if srcset_m:
            consider(srcset_m.group(1), ctx, is_srcset=True)

        for attr in ("data-full-url", "data-large-file", "data-orig-file", "data-src", "data-lazy-src", "data-original", "src"):
            m = re.search(rf'\b{attr}=["\']([^"\']+)["\']', tag, flags=re.I)
            if m:
                consider(m.group(1), ctx)
                break

    # 2. <picture> blocks with <source srcset=...>
    for pic_block in re.findall(r"<picture\b[^>]*>.*?</picture>", raw_html, flags=re.I | re.S):
        alt_m = re.search(r'\balt=["\']([^"\']+)["\']', pic_block, flags=re.I)
        ctx = alt_m.group(1) if alt_m else ""
        for ss in re.findall(r'\b(?:data-srcset|srcset)=["\']([^"\']+)["\']', pic_block, flags=re.I):
            consider(ss, ctx, is_srcset=True)

    # 3. Direct <a href="...jpg/png/webp"> lightbox / full-size menu links
    for href, inner in re.findall(r'<a[^>]+href=["\']([^"\']+)["\'][^>]*>(.*?)</a>', raw_html, flags=re.I | re.S):
        clean_href = clean_url(href)
        if re.search(r"\.(?:jpe?g|png|webp)(?:\?|$)", clean_href, flags=re.I):
            label = re.sub(r"<[^>]+>", " ", inner)
            alt_in = re.search(r'\balt=["\']([^"\']+)["\']', inner, flags=re.I)
            ctx = f"{label} {alt_in.group(1) if alt_in else ''}".strip()
            consider(clean_href, ctx, from_link=True)

    # 4. Inline CSS background-image: url(...)
    for bg_url in re.findall(r'background-image\s*:\s*url\((["\']?)([^)"\']+)\1\)', raw_html, flags=re.I):
        consider(bg_url[1], "")

    return sorted(((sc, u) for u, sc in scored.items()), key=lambda x: -x[0])


def discover_links(base_url: str, page_html: str) -> tuple[list[str], list[tuple[int, str]]]:
    r"""
    Returns (same_domain_menu_subpages, scored_pdf_urls).
    Handles <a>, <iframe>, <embed>, <object>, PDF.js viewer params,
    JSON-escaped PDF URLs (`https:\/\/...pdf`), and Google Drive/Dropbox PDFs.
    """
    same_domain: list[tuple[int, str]] = []
    pdfs: dict[str, int] = {}
    seen_sub: set[str] = set()

    base_parsed = urlparse(base_url)
    base_host = base_parsed.netloc.lower().replace("www.", "")

    raw_links: list[tuple[str, str]] = []
    for href, label in re.findall(r'<a[^>]+href=["\']([^"\']+)["\'][^>]*>(.*?)</a>', page_html, flags=re.I | re.S):
        clean_label = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", label)).strip().lower()
        raw_links.append((href, clean_label))
    for src in re.findall(r'<(?:iframe|embed)[^>]+src=["\']([^"\']+)["\']', page_html, flags=re.I):
        raw_links.append((src, "embedded menu"))
    for data_attr in re.findall(r'<object[^>]+data=["\']([^"\']+)["\']', page_html, flags=re.I):
        raw_links.append((data_attr, "embedded menu"))
    # Catch raw & JSON-escaped .pdf URLs inside Wix/Squarespace/Next.js script blobs
    unescaped_slashes = page_html.replace("\\/", "/").replace("\\u002f", "/").replace("\\u002F", "/")
    for blob_pdf in re.findall(r'https?://[^\s"\'<>\\]+\.pdf(?:\?[^\s"\'<>\\]*)?', unescaped_slashes, flags=re.I):
        raw_links.append((blob_pdf, "script pdf"))

    def add_pdf(pdf_url: str, label: str):
        if is_bad_pdf_url(pdf_url, label):
            return
        lu = pdf_url.lower()
        score = 1
        if any(k in lu or k in label for k in GOOD_PDF_URL_KEYWORDS):
            score += 5
        if any(k in lu or k in label for k in ("main", "food", "dinner", "lunch", "takeout", "all-day", "full")):
            score += 3
        if "breakfast" in lu or "brunch" in lu:
            score += 2
        if "dessert" in lu or "special" in lu:
            score += 1
        prev = pdfs.get(pdf_url, 0)
        if score > prev:
            pdfs[pdf_url] = score

    for href, label in raw_links:
        href = clean_url(href)
        if not href or href.startswith(("javascript:", "mailto:", "tel:", "data:")):
            continue
        full_url = clean_url(urllib.parse.urljoin(base_url, href))
        parsed = urlparse(full_url)
        if parsed.scheme not in ("http", "https"):
            continue
        link_host = parsed.netloc.lower().replace("www.", "")
        lower_url = full_url.lower()

        # Check PDF.js / Google Docs viewer query parameter (`?file=https://...pdf`)
        qs = urllib.parse.parse_qs(parsed.query)
        for qk in ("file", "url", "src", "pdf"):
            for qv in qs.get(qk, []):
                qv_clean = clean_url(urllib.parse.urljoin(base_url, qv))
                if qv_clean.lower().split("?")[0].endswith(".pdf"):
                    add_pdf(qv_clean, label)

        # Direct PDF link (any host)
        if lower_url.split("?")[0].endswith(".pdf"):
            add_pdf(full_url, label)
            continue

        # Google Drive / Dropbox menu links
        if ("drive.google.com" in link_host or "dropbox.com" in link_host) and (
            "menu" in label or "menu" in lower_url or "pdf" in lower_url or "embedded" in label
        ):
            dl_url = normalize_cloud_pdf_url(full_url)
            if dl_url:
                add_pdf(dl_url, label)
            continue

        # Same-domain menu subpages
        if link_host == base_host and full_url != base_url and full_url not in seen_sub:
            if any(skip in lower_url for skip in SUBPAGE_SKIP_KEYWORDS):
                continue
            if re.search(r"\.(?:jpe?g|png|webp|gif|svg|css|js|xml|zip|mp4)$", lower_url.split("?")[0]):
                continue
            sub_score = 0
            if "menu" in parsed.path.lower():
                sub_score += 10
            if "menu" in label:
                sub_score += 8
            if any(k in lower_url or k in label for k in SUBPAGE_MENU_KEYWORDS):
                sub_score += 4
            if sub_score > 0:
                seen_sub.add(full_url)
                same_domain.append((sub_score, full_url))

    same_domain.sort(key=lambda x: -x[0])
    sorted_pdfs = sorted(((sc, u) for u, sc in pdfs.items()), key=lambda x: -x[0])
    return [u for _, u in same_domain[:6]], sorted_pdfs[:5]


def crawl_website_for_menu_assets(start_url: str) -> dict:
    """
    Crawls `start_url` and its menu subpages (plus root origin fallback if `start_url`
    is a deep store-locator page) to discover:
      - `pdf_urls`: ranked list of candidate food-menu PDF URLs
      - `image_candidates`: ranked list of (score, url) direct menu image URLs
    Cached by `start_url` so chain branches sharing a website only crawl once.
    """
    empty = {"pdf_urls": [], "image_candidates": []}
    start_url = clean_url(start_url)
    if not start_url or not start_url.startswith(("http://", "https://")):
        return empty

    host = urlparse(start_url).netloc.lower().replace("www.", "")
    if any(skip in host for skip in SKIP_CRAWL_HOSTS):
        return empty

    with _CACHE_LOCK:
        if start_url in _CRAWL_CACHE:
            return _CRAWL_CACHE[start_url]

    visited: set[str] = set()
    found_pdfs: dict[str, int] = {}
    found_imgs: dict[str, int] = {}

    def record_pdfs(scored_pdfs: list[tuple[int, str]]):
        for sc, u in scored_pdfs:
            if sc > found_pdfs.get(u, 0):
                found_pdfs[u] = sc

    def record_imgs(scored_imgs: list[tuple[int, str]]):
        for sc, u in scored_imgs:
            if sc > found_imgs.get(u, 0):
                found_imgs[u] = sc

    def visit_page(url: str) -> tuple[str, str]:
        if url in visited:
            return "", ""
        visited.add(url)
        try:
            ctype, raw, final_url = fetch_raw_url(url, max_bytes=1_200_000, timeout=9)
        except Exception:
            return "", ""

        final_url = clean_url(final_url)
        if "pdf" in ctype or raw.lstrip().startswith(b"%PDF"):
            if not is_bad_pdf_url(final_url):
                record_pdfs([(15, final_url)])
            return "pdf", final_url
        if any(t in ctype for t in ("image/jpeg", "image/png", "image/webp")):
            if not is_bad_image_url(final_url):
                record_imgs([(12, final_url)])
            return "image", final_url

        page_html = raw.decode("utf-8", errors="ignore")
        is_menu_pg = any(k in final_url.lower() for k in ("menu", "dinner", "lunch", "breakfast", "brunch", "takeout", "food"))
        record_imgs(extract_menu_image_candidates(final_url, page_html, is_menu_pg))
        return page_html, final_url

    # 1. Visit start URL
    home_html, final_home = visit_page(start_url)
    parsed_home = urlparse(final_home or start_url)
    base_origin = f"{parsed_home.scheme}://{parsed_home.netloc}"

    if home_html and home_html not in ("pdf", "image"):
        subpages, pdfs = discover_links(final_home or start_url, home_html)
        record_pdfs(pdfs)

        # If start URL had no menu links, probe /menu and /menus on the same origin
        if not subpages:
            subpages = [f"{base_origin}/menu", f"{base_origin}/menus"]

        # 2. Visit up to 5 menu subpages (never early-exit on text items!)
        for sub_url in subpages[:5]:
            sub_html, sub_final = visit_page(sub_url)
            if sub_html and sub_html not in ("pdf", "image"):
                _, sub_pdfs = discover_links(sub_final or sub_url, sub_html)
                record_pdfs(sub_pdfs)

    # 3. If start_url was a deep location/store page and yielded nothing, also check root origin + /menu
    if not found_pdfs and not found_imgs and parsed_home.path not in ("", "/"):
        root_html, root_final = visit_page(base_origin)
        if root_html and root_html not in ("pdf", "image"):
            root_subs, root_pdfs = discover_links(root_final or base_origin, root_html)
            record_pdfs(root_pdfs)
            for sub_url in root_subs[:2]:
                sub_html, sub_final = visit_page(sub_url)
                if sub_html and sub_html not in ("pdf", "image"):
                    _, sub_pdfs = discover_links(sub_final or sub_url, sub_html)
                    record_pdfs(sub_pdfs)

    res = {
        "pdf_urls": [u for _, u in sorted(((sc, u) for u, sc in found_pdfs.items()), key=lambda x: -x[0])[:4]],
        "image_candidates": sorted(((sc, u) for u, sc in found_imgs.items()), key=lambda x: -x[0])[:12],
    }
    with _CACHE_LOCK:
        _CRAWL_CACHE[start_url] = res
    return res


# --- Image Verification (HTTP + Dimensions + Aspect Ratio) ---
def verify_image_url(url: str) -> tuple[bool, int]:
    """
    Downloads image bytes and verifies it is a readable, non-banner, non-icon menu image.
    Returns (is_valid, pixel_area).
    """
    url = clean_url(url)
    if is_bad_image_url(url):
        return False, 0

    with _CACHE_LOCK:
        if url in _IMG_VALID_CACHE:
            return _IMG_VALID_CACHE[url]

    ok = False
    area = 0
    try:
        ctype, raw, _ = fetch_raw_url(url, max_bytes=8_000_000, timeout=10)
        if raw and ("image" in ctype or raw[:4] in (b"\xff\xd8\xff\xe0", b"\xff\xd8\xff\xe1", b"\x89PNG", b"RIFF")):
            if Image is not None:
                with Image.open(io.BytesIO(raw)) as im:
                    w, h = im.size
                ratio = w / max(h, 1)
                # Readable size + allow tall scrolling menu images (down to 0.12) but reject wide thin banners (> 2.4)
                if min(w, h) >= 320 and max(w, h) >= 480 and 0.12 <= ratio <= 2.4:
                    ok = True
                    area = w * h
            else:
                ok = len(raw) >= 15_000
                area = len(raw)
    except Exception:
        ok = False
        area = 0

    with _CACHE_LOCK:
        _IMG_VALID_CACHE[url] = (ok, area)
    return ok, area


# --- Supabase Storage Helpers ---
def ensure_storage_bucket(supabase_url: str, service_key: str, bucket: str = BUCKET_NAME) -> bool:
    """Ensures the public Supabase Storage bucket exists."""
    endpoint = f"{supabase_url.rstrip('/')}/storage/v1/bucket"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "application/json",
    }
    payload = json.dumps({
        "id": bucket,
        "name": bucket,
        "public": True,
        "allowed_mime_types": ["image/webp", "image/png", "image/jpeg"],
        "file_size_limit": 5_242_880,
    }).encode("utf-8")
    req = urllib.request.Request(endpoint, data=payload, headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return resp.status in (200, 201)
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", errors="ignore").lower()
        if e.code == 409 or "already exists" in body or "duplicate" in body:
            return True
        print(f"[!] Could not create storage bucket `{bucket}`: HTTP {e.code} {body}")
        return False


def upload_webp_to_supabase(
    supabase_url: str,
    service_key: str,
    object_path: str,
    webp_bytes: bytes,
    bucket: str = BUCKET_NAME,
) -> str | None:
    """Uploads WebP bytes to Supabase Storage with x-upsert and returns the public URL."""
    base = supabase_url.rstrip("/")
    upload_url = f"{base}/storage/v1/object/{bucket}/{object_path}"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "image/webp",
        "x-upsert": "true",
        "Cache-Control": "public, max-age=31536000",
    }
    req = urllib.request.Request(upload_url, data=webp_bytes, headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            if resp.status in (200, 201):
                return f"{base}/storage/v1/object/public/{bucket}/{object_path}"
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", errors="ignore")
        print(f"   [!] Storage upload failed ({object_path}): HTTP {e.code} {body[:120]}")
    except Exception as e:
        print(f"   [!] Storage upload error ({object_path}): {e}")
    return None


def slugify(text: str) -> str:
    s = re.sub(r"[^a-z0-9]+", "-", (text or "").lower()).strip("-")
    return s[:40] or "menu"


# --- PDF -> WebP Rendering ---
def looks_like_menu_pdf(doc) -> bool:
    """Sanity-checks a PyMuPDF document to reject compliance/allergen/nutrition/flyer/giant non-menu PDFs."""
    page_count = len(doc)
    if page_count == 0 or page_count > 18:
        return False

    sample_text = ""
    for i in range(min(page_count, 3)):
        try:
            sample_text += "\n" + (doc[i].get_text("text") or "")
        except Exception:
            pass

    lower = sample_text.lower()
    if any(marker in lower for marker in BAD_PDF_TEXT_MARKERS):
        return False

    # Scanned / outlined graphic menu PDF with minimal selectable text
    if len(sample_text.strip()) < 80:
        return page_count <= 8

    price_hits = len(MENU_TEXT_PRICE_RE.findall(sample_text))
    menu_word_hits = sum(
        1 for w in (
            "appetizer", "entree", "entrée", "main", "salad", "soup", "burger",
            "pizza", "pasta", "sandwich", "chicken", "beef", "shrimp", "noodle",
            "rice", "curry", "sushi", "roll", "taco", "breakfast", "lunch",
            "dinner", "dessert", "side", "combo", "platter", "served with", "menu",
        )
        if w in lower
    )
    return price_hits >= 3 or menu_word_hits >= 3


def render_pdf_and_upload(
    pdf_url: str,
    restaurant_name: str,
    supabase_url: str | None,
    service_key: str | None,
    max_pages: int = MAX_PDF_PAGES_PER_RESTAURANT,
    dry_run: bool = False,
) -> list[str]:
    """
    Downloads a PDF menu, validates it, renders up to `max_pages` pages to WebP,
    uploads to Supabase Storage (unless `dry_run`), and returns the public URLs.
    Cached by `pdf_url` so chain branches sharing the same PDF render/upload only once.
    """
    if pymupdf is None or Image is None:
        return []

    pdf_url = clean_url(pdf_url)
    with _CACHE_LOCK:
        if pdf_url in _PDF_RENDER_CACHE:
            return list(_PDF_RENDER_CACHE[pdf_url])

    urls: list[str] = []
    try:
        ctype, raw, _ = fetch_raw_url(pdf_url, max_bytes=15_000_000, timeout=15)
        if not raw or not ("pdf" in ctype or raw.lstrip().startswith(b"%PDF")):
            with _CACHE_LOCK:
                _PDF_RENDER_CACHE[pdf_url] = []
            return []

        doc = pymupdf.open(stream=raw, filetype="pdf")
        try:
            if not looks_like_menu_pdf(doc):
                with _CACHE_LOCK:
                    _PDF_RENDER_CACHE[pdf_url] = []
                return []

            url_hash = hashlib.sha1(pdf_url.encode("utf-8")).hexdigest()[:10]
            folder = f"{slugify(restaurant_name)}-{url_hash}"
            num_pages = min(len(doc), max_pages)

            for idx in range(num_pages):
                page = doc[idx]
                rect = page.rect
                if rect.width <= 0 or rect.height <= 0:
                    continue
                scale = min(max(PDF_RENDER_TARGET_WIDTH / rect.width, 1.0), 2.5)
                pix = page.get_pixmap(matrix=pymupdf.Matrix(scale, scale), alpha=False)
                img = Image.frombytes("RGB", [pix.width, pix.height], pix.samples)

                if img.width > 1600:
                    new_h = int(img.height * (1600 / img.width))
                    img = img.resize((1600, new_h), Image.Resampling.LANCZOS)

                buf = io.BytesIO()
                img.save(buf, format="WEBP", quality=WEBP_QUALITY, method=4)
                webp_bytes = buf.getvalue()

                object_path = f"{folder}/page-{idx + 1}.webp"
                if dry_run or not supabase_url or not service_key:
                    urls.append(f"[DRY-RUN-PDF]{object_path}")
                else:
                    pub_url = upload_webp_to_supabase(supabase_url, service_key, object_path, webp_bytes)
                    if pub_url:
                        urls.append(pub_url)
        finally:
            doc.close()
    except Exception:
        urls = []

    with _CACHE_LOCK:
        _PDF_RENDER_CACHE[pdf_url] = list(urls)
    return urls


# --- Sibling Branch Propagation ---
def propagate_menu_photos_within_kw(restaurants: list[dict]) -> int:
    """
    Propagates `menu_photo_urls` across sibling KW branches of the exact same brand
    (e.g., multiple locations of Coffee Culture, Williams, Jack's, etc.).
    """
    brand_best: dict[str, list[str]] = {}
    for r in restaurants:
        photos = r.get("menu_photo_urls") or []
        if not photos:
            continue
        bkey = normalize_name(strip_location_suffix(r.get("name", "")))
        if len(bkey) < 5:
            continue
        prev = brand_best.get(bkey)
        if not prev or len(photos) > len(prev):
            brand_best[bkey] = list(photos)

    propagated = 0
    for r in restaurants:
        if r.get("menu_photo_urls"):
            continue
        bkey = normalize_name(strip_location_suffix(r.get("name", "")))
        donor = brand_best.get(bkey)
        if donor:
            r["menu_photo_urls"] = list(donor)
            propagated += 1
    return propagated


# --- Supabase Sync (`menu_photo_urls` only) ---
def sync_menu_photos_to_supabase(
    restaurants: list[dict],
    supabase_url: str,
    service_key: str,
    updated_keys: set[tuple[str, str]] | None = None,
):
    if not check_menu_photo_column(supabase_url, service_key):
        print("[!] Column `menu_photo_urls` not found on Supabase `public.locations`. Skipping DB sync.")
        return

    db_rows = fetch_supabase_locations(supabase_url, service_key)
    row_by_key = {norm_key(r.get("name", ""), r.get("address", "")): r["id"] for r in db_rows}

    tasks = []
    for item in restaurants:
        nk = norm_key(item.get("name", ""), item.get("address", ""))
        if updated_keys is not None and nk not in updated_keys:
            continue
        row_id = row_by_key.get(nk)
        if row_id:
            tasks.append((row_id, {"menu_photo_urls": item.get("menu_photo_urls") or []}))

    if not tasks:
        print("No Supabase rows needed syncing.")
        return

    print(f"Syncing `menu_photo_urls` for {len(tasks)} restaurants to Supabase `public.locations`...")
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

    print(f"[SUCCESS] Synced `menu_photo_urls` for {updated}/{len(tasks)} restaurants to Supabase!")


def main():
    parser = argparse.ArgumentParser(
        description="Full-catalog menu photo collector: cleanup + PDF-to-WebP (Supabase Storage) + website menu image crawl."
    )
    parser.add_argument("--dry-run", action="store_true", help="Discover and validate without uploading or writing JSON/DB.")
    parser.add_argument("--sync-only", action="store_true", help="Only sync existing `menu_photo_urls` from JSON to Supabase.")
    parser.add_argument("--skip-pdfs", action="store_true", help="Skip PDF rendering/upload; only clean + crawl website images.")
    parser.add_argument("--refresh-pdfs", action="store_true", help="Re-render and re-upload PDFs even if Supabase Storage URLs exist.")
    parser.add_argument("--limit", type=int, default=0, help="Process only the first N restaurants (for quick testing).")
    parser.add_argument("--workers", type=int, default=14, help="Concurrent HTTP workers (default: 14).")
    args = parser.parse_args()

    script_dir = os.path.dirname(__file__)
    json_path = os.path.join(script_dir, "kw_restaurants.json")
    with open(json_path, "r", encoding="utf-8") as f:
        restaurants = json.load(f)

    env = load_env_vars()
    supabase_url = os.getenv("SUPABASE_URL") or env.get("supabase-url")
    service_key = (
        os.getenv("SUPABASE_SERVICE_ROLE_KEY")
        or env.get("supabase-service-role-key")
        or env.get("supabase-key")
    )

    if args.sync_only:
        if not supabase_url or not service_key:
            print("[!] Missing Supabase credentials in .env.")
            return
        sync_menu_photos_to_supabase(restaurants, supabase_url, service_key, updated_keys=None)
        return

    if not args.skip_pdfs and (pymupdf is None or Image is None):
        print("[!] PyMuPDF (`pymupdf`) or Pillow (`pillow`) is not installed.")
        print("    Install with: python -m pip install pymupdf pillow")
        print("    Continuing without PDF rendering...")

    if not args.dry_run and not args.skip_pdfs and pymupdf is not None:
        if not supabase_url or not service_key:
            print("[!] Missing Supabase credentials; PDF rendering requires Supabase Storage upload.")
            return
        if not ensure_storage_bucket(supabase_url, service_key, BUCKET_NAME):
            print(f"[!] Failed to ensure Supabase Storage bucket `{BUCKET_NAME}`. Aborting.")
            return
        print(f"Supabase Storage bucket `{BUCKET_NAME}` is ready (public).")

    target_indices = list(range(len(restaurants)))
    if args.limit > 0:
        target_indices = target_indices[:args.limit]

    before_count = sum(1 for r in restaurants if r.get("menu_photo_urls"))
    before_total_urls = sum(len(r.get("menu_photo_urls") or []) for r in restaurants)
    print(f"Loaded {len(restaurants)} restaurants ({before_count} currently have menu_photo_urls, {before_total_urls} URLs).")
    print(f"Scanning {len(target_indices)} restaurants (workers={args.workers}, dry_run={args.dry_run}, pdfs={not args.skip_pdfs and pymupdf is not None})...\n")

    stats = {
        "cleaned_removed": 0,
        "pdf_restaurants": 0,
        "pdf_pages": 0,
        "web_img_restaurants": 0,
        "web_imgs_verified": 0,
    }
    stats_lock = threading.Lock()
    updated_keys: set[tuple[str, str]] = set()
    examples_added: list[tuple[str, str, int]] = []
    examples_cleaned: list[tuple[str, int, int]] = []

    def process_one(idx: int):
        item = restaurants[idx]
        name = item.get("name", "")
        old_urls = list(item.get("menu_photo_urls") or [])

        # Stage 0: Clean & verify existing URLs (preserve already-uploaded Supabase Storage URLs)
        cleaned_existing: list[tuple[str, int]] = []  # (url, area)
        seen_canon: dict[str, tuple[str, int]] = {}
        for raw_u in old_urls:
            u = clean_url(raw_u)
            if not u:
                continue
            if f"/storage/v1/object/public/{BUCKET_NAME}/" in u:
                cleaned_existing.append((u, 10_000_000))
                continue
            ok, area = verify_image_url(u)
            if ok:
                ck = canonical_image_key(u)
                prev = seen_canon.get(ck)
                if not prev or area > prev[1]:
                    seen_canon[ck] = (u, area)

        for u, area in seen_canon.values():
            cleaned_existing.append((u, area))

        cleaned_existing_urls = [u for u, _ in cleaned_existing]
        removed = len(old_urls) - len(cleaned_existing_urls)
        if removed > 0:
            with stats_lock:
                stats["cleaned_removed"] += removed
                if len(examples_cleaned) < 12:
                    examples_cleaned.append((name, len(old_urls), len(cleaned_existing_urls)))

        # Stage 1: Full website crawl for PDFs & menu images (skip re-rendering if PDFs already hosted)
        has_hosted_pdf = any(f"/storage/v1/object/public/{BUCKET_NAME}/" in u for u in cleaned_existing_urls)
        menu_url = item.get("menu_url") or ""
        crawl = (
            {"pdf_urls": [], "image_candidates": []}
            if (has_hosted_pdf and not args.refresh_pdfs)
            else (crawl_website_for_menu_assets(menu_url) if menu_url else {"pdf_urls": [], "image_candidates": []})
        )

        # Stage 2: Render up to MAX_PDF_PAGES_PER_RESTAURANT pages from discovered PDFs
        pdf_photo_urls: list[str] = []
        if not args.skip_pdfs and pymupdf is not None and crawl["pdf_urls"]:
            remaining_pages = MAX_PDF_PAGES_PER_RESTAURANT
            for pdf_u in crawl["pdf_urls"][:2]:
                if remaining_pages <= 0:
                    break
                rendered = render_pdf_and_upload(
                    pdf_u,
                    name,
                    supabase_url,
                    service_key,
                    max_pages=remaining_pages,
                    dry_run=args.dry_run,
                )
                if rendered:
                    pdf_photo_urls.extend(rendered)
                    remaining_pages -= len(rendered)

        # Stage 3: Verify & deduplicate direct website menu images (keep largest CMS variant)
        needed_imgs = max(0, MAX_PHOTOS_PER_RESTAURANT - len(pdf_photo_urls))
        verified_by_canon: dict[str, tuple[int, int, str]] = {}  # canon -> (score, area, url)
        existing_canons = {canonical_image_key(u) for u in cleaned_existing_urls}
        if needed_imgs > 0 and crawl["image_candidates"]:
            for score, cand_u in crawl["image_candidates"]:
                ck = canonical_image_key(cand_u)
                if ck in existing_canons:
                    continue
                ok, area = verify_image_url(cand_u)
                if not ok:
                    continue
                prev = verified_by_canon.get(ck)
                if not prev or (area > prev[1]):
                    verified_by_canon[ck] = (score, area, cand_u)
                if len(verified_by_canon) >= needed_imgs * 2:
                    break

        ranked_new_web = sorted(verified_by_canon.values(), key=lambda x: (-x[0], -x[1]))
        new_web_imgs = [u for _, _, u in ranked_new_web[:needed_imgs]]

        # Combine: rendered PDF pages first (highest readability & self-hosted), then verified website images
        merged: list[str] = []
        for u in (pdf_photo_urls + cleaned_existing_urls + new_web_imgs):
            if u and u not in merged:
                merged.append(u)
            if len(merged) >= MAX_PHOTOS_PER_RESTAURANT:
                break

        with stats_lock:
            if pdf_photo_urls:
                stats["pdf_restaurants"] += 1
                stats["pdf_pages"] += len(pdf_photo_urls)
            if new_web_imgs:
                stats["web_img_restaurants"] += 1
                stats["web_imgs_verified"] += len(new_web_imgs)
            if merged and not old_urls and len(examples_added) < 25:
                src = "PDF" if pdf_photo_urls else "WEB"
                examples_added.append((name, src, len(merged)))

        return idx, old_urls, merged

    done = 0
    total = len(target_indices)
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as executor:
        futures = [executor.submit(process_one, idx) for idx in target_indices]
        for fut in concurrent.futures.as_completed(futures):
            idx, old_urls, merged = fut.result()
            done += 1
            if done % 50 == 0 or done == total:
                print(
                    f"   Progress: {done}/{total} | "
                    f"PDFs={stats['pdf_restaurants']} ({stats['pdf_pages']}p) | "
                    f"WebImgs=+{stats['web_img_restaurants']} | "
                    f"JunkRemoved={stats['cleaned_removed']}"
                )
            if merged != old_urls:
                restaurants[idx]["menu_photo_urls"] = merged
                nk = norm_key(restaurants[idx].get("name", ""), restaurants[idx].get("address", ""))
                updated_keys.add(nk)

    # Stage 4: Propagate across sibling KW chain branches
    propagated = propagate_menu_photos_within_kw(restaurants)
    if propagated:
        for r in restaurants:
            if r.get("menu_photo_urls"):
                updated_keys.add(norm_key(r.get("name", ""), r.get("address", "")))

    after_count = sum(1 for r in restaurants if r.get("menu_photo_urls"))
    after_total_urls = sum(len(r.get("menu_photo_urls") or []) for r in restaurants)

    print("\n=== Menu Photo Collection Summary ===")
    print(f"  False-positive / broken URLs removed:  {stats['cleaned_removed']}")
    print(f"  Restaurants with rendered PDF menus:   {stats['pdf_restaurants']} ({stats['pdf_pages']} WebP pages)")
    print(f"  Restaurants with new website images:   {stats['web_img_restaurants']} ({stats['web_imgs_verified']} verified images)")
    print(f"  Sibling KW branch propagations:        +{propagated}")
    print(f"  Restaurants with menu_photo_urls:      {before_count} -> {after_count} / {len(restaurants)} ({after_count / len(restaurants) * 100:.1f}%)")
    print(f"  Total verified menu photo URLs:        {before_total_urls} -> {after_total_urls}")

    if examples_cleaned:
        print("\n  Sample cleaned false-positive / broken entries:")
        for nm, old_n, new_n in examples_cleaned[:10]:
            print(f"    • {nm}: {old_n} -> {new_n} URLs")

    if examples_added:
        print("\n  Sample newly populated restaurants:")
        for nm, src, cnt in examples_added[:20]:
            print(f"    • [{src}] {nm} ({cnt} photo{'s' if cnt != 1 else ''})")

    if args.dry_run:
        print("\n[DRY RUN] No files were uploaded, and kw_restaurants.json / Supabase were not modified.")
        return

    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(restaurants, f, indent=2)
    print(f"\nSaved updated dataset to {json_path}.")

    if updated_keys and supabase_url and service_key:
        sync_menu_photos_to_supabase(restaurants, supabase_url, service_key, updated_keys=updated_keys)
    elif not supabase_url or not service_key:
        print("[!] Missing Supabase credentials in .env; skipped DB sync.")


if __name__ == "__main__":
    main()
