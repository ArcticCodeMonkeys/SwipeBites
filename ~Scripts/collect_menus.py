# AI-generated: written with Gemini (Gemini CLI / Antigravity) and reviewed by Josh.
# The requirements and plan are in ~Documentation/genai/menu-collection/.
"""
Collects multi-photo food galleries (`photo_urls`), strictly verified website-scraped
menu items (`menu_items`), and menu/website links (`menu_url`) for all 450 KW restaurants
in `~Scripts/kw_restaurants.json`, and syncs them directly to the Supabase `locations` table.

Strict Non-Hallucination Policy:
- Zero hardcoded chain menus or cuisine fallback lists.
- `menu_items` is populated ONLY when real menu items with prices (or schema.org `MenuItem`
  objects) are directly scraped from the restaurant's official website (`menu_url`).
- If a restaurant's website does not expose a scrapable text menu (e.g., PDF/image menu,
  JS-only portal, or no website), `menu_items` is set to `None` (`null` in JSON/DB), and
  the restaurant relies on `photo_urls` (food/menu photos from Google Places) and `menu_url`.
"""

import concurrent.futures
import html
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collect_data import KW_CENTERS, TYPE_BATCHES, load_google_key, norm_key, resolve_photo_url
from enrich_restaurants import load_env_vars


def resolve_photo_with_retry(api_key: str, photo_name: str) -> str | None:
    for attempt in range(3):
        url = resolve_photo_url(api_key, photo_name)
        if url:
            return url
        time.sleep(0.5 * (attempt + 1))
    return None


# --- 1. Fetch Details (Website & Photos) from Google Places ---
def fetch_all_place_details(api_key: str, restaurants: list[dict]) -> dict[tuple[str, str], dict]:
    nearby_url = "https://places.googleapis.com/v1/places:searchNearby"
    text_url = "https://places.googleapis.com/v1/places:searchText"
    headers = {
        "Content-Type": "application/json",
        "X-Goog-Api-Key": api_key,
        "X-Goog-FieldMask": (
            "places.id,places.displayName,places.formattedAddress,"
            "places.websiteUri,places.photos"
        ),
    }

    target_keys = {norm_key(r.get("name", ""), r.get("address", "")) for r in restaurants}
    details_by_key: dict[tuple[str, str], dict] = {}
    details_by_name: dict[str, dict] = {}

    def record_places(places_list: list[dict]):
        for p in places_list:
            pname = p.get("displayName", {}).get("text", "")
            paddr = p.get("formattedAddress", "")
            nk = norm_key(pname, paddr)
            if nk in target_keys and nk not in details_by_key:
                details_by_key[nk] = p
            if pname:
                details_by_name[pname.strip().lower()] = p

    print("1. Batch-fetching website URIs and multi-photo arrays from Google Places...")
    for hub_name, lat, lng, radius in KW_CENTERS[:20]:
        if len(details_by_key) >= len(target_keys):
            break
        for batch_types in TYPE_BATCHES:
            payload = {
                "includedTypes": batch_types,
                "maxResultCount": 20,
                "locationRestriction": {
                    "circle": {"center": {"latitude": lat, "longitude": lng}, "radius": radius}
                },
            }
            req = urllib.request.Request(nearby_url, data=json.dumps(payload).encode("utf-8"), headers=headers)
            try:
                with urllib.request.urlopen(req, timeout=15) as resp:
                    data = json.loads(resp.read().decode("utf-8"))
                    record_places(data.get("places", []))
            except Exception:
                pass

    print(f"   Matched {len(details_by_key)}/{len(target_keys)} places via hub batches.")

    missing = [
        r for r in restaurants
        if norm_key(r.get("name", ""), r.get("address", "")) not in details_by_key
    ]
    if missing:
        print(f"   Fetching remaining {len(missing)} places via targeted searchText...")

        def fetch_one(item: dict):
            q = f"{item.get('name', '')} {item.get('address', '')}"
            payload = {"textQuery": q, "maxResultCount": 1}
            req = urllib.request.Request(text_url, data=json.dumps(payload).encode("utf-8"), headers=headers)
            try:
                with urllib.request.urlopen(req, timeout=12) as resp:
                    data = json.loads(resp.read().decode("utf-8"))
                    places = data.get("places", [])
                    if places:
                        return norm_key(item.get("name", ""), item.get("address", "")), places[0]
            except Exception:
                pass
            return norm_key(item.get("name", ""), item.get("address", "")), None

        with concurrent.futures.ThreadPoolExecutor(max_workers=8) as executor:
            for nk, p in executor.map(fetch_one, missing):
                if p:
                    details_by_key[nk] = p
                elif nk[0] in details_by_name:
                    details_by_key[nk] = details_by_name[nk[0]]

    print(f"   Total matched with Google Places details: {len(details_by_key)}/{len(target_keys)}.\n")
    return details_by_key


# --- 2. Strict Website HTML / JSON-LD Menu Scraper ---
def fetch_url(url: str) -> tuple[str, str]:
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": (
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            )
        },
    )
    with urllib.request.urlopen(req, timeout=7) as resp:
        ctype = (resp.headers.get("Content-Type") or "").lower()
        if "pdf" in ctype or url.lower().endswith(".pdf"):
            return ("application/pdf", "")
        if any(img in ctype for img in ["image/", "jpeg", "png", "webp"]):
            return (ctype, "")
        return (ctype, resp.read(300_000).decode("utf-8", errors="ignore"))


def find_candidate_subpages(base_url: str, page_html: str) -> list[str]:
    matches = re.findall(r'<a[^>]+href=["\']([^"\']+)["\'][^>]*>(.*?)</a>', page_html, flags=re.I | re.S)
    menu_links = []
    location_links = []
    seen = set()
    base_host = urllib.parse.urlparse(base_url).netloc.lower().replace("www.", "")

    for href, label in matches:
        if href.startswith(("javascript:", "#", "mailto:", "tel:")):
            continue
        full_url = urllib.parse.urljoin(base_url, href)
        if full_url in seen or full_url == base_url:
            continue
        parsed = urllib.parse.urlparse(full_url)
        link_host = parsed.netloc.lower().replace("www.", "")
        # Stay on the restaurant's own domain (or direct PDF)
        if link_host and base_host and link_host != base_host and not full_url.lower().endswith(".pdf"):
            continue

        clean_label = re.sub(r"<[^>]+>", "", label).strip().lower()
        href_lower = href.lower()
        if any(skip in href_lower for skip in ["wine", "booze", "drink", "kids", "catering", "facebook", "instagram", "twitter", "gift", "career", "job", "login", "cart"]):
            continue

        if any(k in href_lower or k in clean_label for k in ["all-day", "dinner", "lunch", "breakfast", "food-menu", "main-menu", "our-menu", "menus", "menu"]):
            seen.add(full_url)
            menu_links.append(full_url)
        elif "waterloo" in href_lower or "kitchener" in href_lower or "waterloo" in clean_label:
            seen.add(full_url)
            location_links.append(full_url)

    return menu_links[:3] + location_links[:1]


SKIP_PHRASES = [
    "copyright", "all rights", "gift card", "privacy", "terms", "contact",
    "catering", "order online", "skip to", "add chicken", "add steak",
    "add salmon", "add shrimp", "add ", "extra ", "upgrade", "substitute",
    "regular", "main course", "price", "cart", "subtotal", "delivery",
    "pickup", "sign in", "log in", "password", "voucher", "coupon", "total",
    "tax", "fee", "minimum", "discount", "off ", "save ", "starting at",
    "under $", "over $", "per person", "deposit", "reward", "points",
    "step 1", "step 2", "step 3", "choose ", "select ", "option", "combo 1",
    "combo 2", "combo 3", "combo 4", "shipping", "balance", "card"
]


def extract_jsonld_menu_items(raw_html: str) -> list[str]:
    """Extracts schema.org MenuItem objects from <script type='application/ld+json'>."""
    items = []
    seen = set()
    scripts = re.findall(
        r'<script[^>]+type=["\']application/ld\+json["\'][^>]*>(.*?)</script>',
        raw_html,
        flags=re.I | re.S,
    )

    def walk(node):
        if isinstance(node, dict):
            ntype = str(node.get("@type") or "").lower()
            if ntype == "menuitem":
                name = (node.get("name") or "").strip()
                offers = node.get("offers")
                price = None
                if isinstance(offers, dict) and offers.get("price"):
                    price = f"${offers['price']}"
                if name and 3 <= len(name) <= 55 and name.lower() not in seen:
                    seen.add(name.lower())
                    items.append(f"{name} ({price})" if price else name)
            for v in node.values():
                walk(v)
        elif isinstance(node, list):
            for elem in node:
                walk(elem)

    for s in scripts:
        try:
            data = json.loads(s.strip())
            walk(data)
        except Exception:
            pass
    return items


def scrape_menu_items_from_html(raw_html: str) -> list[str]:
    """
    Strictly extracts menu items that appear with an explicit price ($XX.XX) on the
    restaurant's webpage or in schema.org MenuItem JSON-LD.
    Requires at least 3 valid menu items on the page to prevent false positives.
    """
    items = extract_jsonld_menu_items(raw_html)
    seen = {re.sub(r"\s*\(\$[0-9.]+\)", "", i).strip().lower() for i in items}

    def add_item(dish_name: str, price: str):
        dish_name = html.unescape(re.sub(r"\s+", " ", dish_name)).strip(" -–•|:*#.,")
        if not (4 <= len(dish_name) <= 50):
            return
        if not re.match(r"^[A-Za-z]", dish_name):
            return
        # Reject strings with digits unless common like "2 Eggs" or "3 Cheese"
        if re.search(r"\d{3,}", dish_name):
            return
        lower = dish_name.lower()
        if any(w in lower for w in SKIP_PHRASES):
            return
        # Must look like a dish name (1 to 7 words)
        words = dish_name.split()
        if not (1 <= len(words) <= 7):
            return
        if lower not in seen:
            seen.add(lower)
            title_name = dish_name.title() if dish_name.isupper() else dish_name
            items.append(f"{title_name} ({price})")

    cleaned = re.sub(r"<(script|style|noscript|svg|footer|nav|header)[^>]*>.*?</\1>", " ", raw_html, flags=re.I | re.S)
    text_lines = [
        html.unescape(re.sub(r"<[^>]+>", " ", line)).strip()
        for line in re.split(r"</(?:div|li|tr|p|h[1-6]|article|section|span|td|dt|dd)>", cleaned, flags=re.I)
    ]
    text_lines = [re.sub(r"\s+", " ", l) for l in text_lines if l.strip()]

    inline_price_re = re.compile(r"^([A-Za-z][A-Za-z\s&'’\-\(\)/,]{3,44}?)\s+(\$\s?\d{1,2}(?:\.\d{2})?)$")
    standalone_price_re = re.compile(r"^(\$\s?\d{1,2}(?:\.\d{2})?)(?:\s*-\s*price|\s*-\s*regular)?$", re.I)

    for idx, line in enumerate(text_lines):
        m_inline = inline_price_re.match(line)
        if m_inline:
            add_item(m_inline.group(1), m_inline.group(2).replace(" ", ""))
            continue

        m_price = standalone_price_re.match(line)
        if m_price and idx >= 1:
            price_str = m_price.group(1).replace(" ", "")
            prev1 = text_lines[idx - 1]
            prev2 = text_lines[idx - 2] if idx >= 2 else ""
            if (
                prev2
                and (prev2.isupper() or len(prev2) < len(prev1))
                and 4 <= len(prev2) <= 46
                and not standalone_price_re.match(prev2)
                and not any(w in prev2.lower() for w in SKIP_PHRASES)
            ):
                add_item(prev2, price_str)
            elif 4 <= len(prev1) <= 46:
                add_item(prev1, price_str)

    # Require at least 3 distinct priced items to confirm it's an actual menu page
    if len(items) < 3:
        return []
    return items[:10]


def scrape_verified_menu(item: dict, place_detail: dict | None) -> tuple[list[str] | None, str | None]:
    """
    Returns (menu_items_or_None, menu_url_or_None).
    Never invents or falls back to generic items.
    """
    website = (place_detail or {}).get("websiteUri") or item.get("menu_url")
    if not website:
        return None, None

    best_items: list[str] = []
    best_url = website
    pdf_url = None

    try:
        ctype, home_html = fetch_url(website)
        if ctype == "application/pdf":
            return None, website
        if home_html:
            home_items = scrape_menu_items_from_html(home_html)
            if len(home_items) >= 3:
                best_items = home_items
                best_url = website

            for sub_url in find_candidate_subpages(website, home_html):
                if len(best_items) >= 6:
                    break
                try:
                    sub_ctype, sub_html = fetch_url(sub_url)
                    if sub_ctype == "application/pdf":
                        pdf_url = pdf_url or sub_url
                    elif sub_html:
                        # Also check if location subpage links to a PDF menu
                        for nested_url in find_candidate_subpages(sub_url, sub_html):
                            if nested_url.lower().endswith(".pdf"):
                                pdf_url = pdf_url or nested_url
                        sub_items = scrape_menu_items_from_html(sub_html)
                        if len(sub_items) > len(best_items):
                            best_items = sub_items
                            best_url = sub_url
                except Exception:
                    pass
    except Exception:
        pass

    if best_items:
        return best_items, best_url
    return None, (pdf_url or website)


# --- 3. Supabase Sync ---
def check_supabase_menu_columns(supabase_url: str, service_key: str) -> bool:
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,photo_urls,menu_items,menu_url&limit=1"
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


def fetch_supabase_locations(supabase_url: str, service_key: str) -> list[dict]:
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,name,address&limit=2000"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
    }
    req = urllib.request.Request(endpoint, headers=headers)
    with urllib.request.urlopen(req, timeout=15) as resp:
        return json.loads(resp.read().decode("utf-8"))


def patch_supabase_location(supabase_url: str, service_key: str, row_id: str, payload: dict) -> int:
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?id=eq.{row_id}"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "application/json",
        "Prefer": "return=minimal",
    }
    req = urllib.request.Request(endpoint, data=json.dumps(payload).encode("utf-8"), headers=headers, method="PATCH")
    with urllib.request.urlopen(req, timeout=15) as resp:
        return resp.status


def sync_to_supabase(restaurants: list[dict]):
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

    has_cols = check_supabase_menu_columns(supabase_url, service_key)
    if not has_cols:
        print("\n[!] Note: Columns `photo_urls`, `menu_items`, `menu_url` do not exist on Supabase `locations` yet.")
        print("    Run this SQL in your Supabase SQL Editor, then run `python collect_menus.py --sync-only`:")
        print("    --------------------------------------------------------------------------------")
        print("    ALTER TABLE locations")
        print("      ADD COLUMN IF NOT EXISTS photo_urls TEXT[] DEFAULT '{}',")
        print("      ADD COLUMN IF NOT EXISTS menu_items TEXT[],")
        print("      ADD COLUMN IF NOT EXISTS menu_url TEXT;")
        print("    --------------------------------------------------------------------------------")
        return

    print("Syncing `photo_urls`, `menu_items`, and `menu_url` to Supabase `locations`...")
    db_rows = fetch_supabase_locations(supabase_url, service_key)
    row_by_key = {norm_key(r.get("name", ""), r.get("address", "")): r["id"] for r in db_rows}

    tasks = []
    for item in restaurants:
        nk = norm_key(item.get("name", ""), item.get("address", ""))
        row_id = row_by_key.get(nk)
        if row_id:
            tasks.append((
                row_id,
                {
                    "photo_urls": item.get("photo_urls") or [],
                    "menu_items": item.get("menu_items"),
                    "menu_url": item.get("menu_url"),
                },
            ))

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

    print(f"[SUCCESS] Synced `photo_urls`, `menu_items`, and `menu_url` to {updated}/{len(restaurants)} rows in Supabase!")


def main():
    json_path = os.path.join(os.path.dirname(__file__), "kw_restaurants.json")
    with open(json_path, "r", encoding="utf-8") as f:
        restaurants = json.load(f)

    print(f"Loaded {len(restaurants)} restaurants from {json_path}\n")

    if "--sync-only" in sys.argv:
        sync_to_supabase(restaurants)
        return

    api_key = load_google_key()
    details_by_key = fetch_all_place_details(api_key, restaurants)

    # Step 2: Resolve any missing extra photos
    print("2. Checking for any remaining restaurants needing extra food photos...")
    extra_photo_tasks = []
    for idx, item in enumerate(restaurants):
        existing_gallery = item.get("photo_urls") or []
        if len(existing_gallery) >= 3:
            continue
        nk = norm_key(item.get("name", ""), item.get("address", ""))
        detail = details_by_key.get(nk) or {}
        photos = detail.get("photos") or []
        for p in photos[1:3]:
            if p.get("name"):
                extra_photo_tasks.append((idx, p["name"]))

    extra_photos_by_idx: dict[int, list[str]] = {i: [] for i in range(len(restaurants))}
    if extra_photo_tasks:
        print(f"   Resolving {len(extra_photo_tasks)} remaining food photo references...")
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
            fut_map = {
                executor.submit(resolve_photo_with_retry, api_key, pname): idx
                for idx, pname in extra_photo_tasks
            }
            for fut in concurrent.futures.as_completed(fut_map):
                idx = fut_map[fut]
                url = fut.result()
                if url:
                    extra_photos_by_idx[idx].append(url)

    # Step 3: Strictly scrape verified website menus (or set menu_items = None)
    print("3. Scraping verified menus from official restaurant websites (setting unscrapable to null)...")

    def process_menu(idx_and_item):
        idx, item = idx_and_item
        nk = norm_key(item.get("name", ""), item.get("address", ""))
        detail = details_by_key.get(nk)
        menu_items, menu_url = scrape_verified_menu(item, detail)
        return idx, menu_items, menu_url

    with concurrent.futures.ThreadPoolExecutor(max_workers=16) as executor:
        results = list(executor.map(process_menu, enumerate(restaurants)))

    for idx, menu_items, menu_url in results:
        item = restaurants[idx]
        hero = item.get("photo_url")
        existing_gallery = item.get("photo_urls") or []
        gallery = []
        for u in ([hero] + existing_gallery + extra_photos_by_idx.get(idx, [])):
            if u and u not in gallery:
                gallery.append(u)
        item["photo_urls"] = gallery[:4]
        item["menu_items"] = menu_items
        item["menu_url"] = menu_url

    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(restaurants, f, indent=2)

    with_menus = sum(1 for r in restaurants if r.get("menu_items"))
    null_menus = sum(1 for r in restaurants if not r.get("menu_items"))
    with_multi_photos = sum(1 for r in restaurants if len(r.get("photo_urls") or []) >= 2)
    with_menu_url = sum(1 for r in restaurants if r.get("menu_url"))
    print(f"\nSaved strictly verified dataset to {json_path}:")
    print(f"   - Restaurants with verified scraped menu_items: {with_menus}/{len(restaurants)}")
    print(f"   - Restaurants with null menu_items (no scrapable HTML menu): {null_menus}/{len(restaurants)}")
    print(f"   - Restaurants with multi-photo food gallery:    {with_multi_photos}/{len(restaurants)}")
    print(f"   - Restaurants with verifiable menu_url:         {with_menu_url}/{len(restaurants)}\n")

    sync_to_supabase(restaurants)


if __name__ == "__main__":
    main()
