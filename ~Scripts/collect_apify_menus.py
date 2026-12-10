# AI-generated: written with Gemini (Gemini CLI / Antigravity) and reviewed by Josh.
# The requirements and plan are in ~Documentation/genai/menu-collection/.
"""
Fetches structured restaurant menus (`menu_items`) and real food dish photos (`photo_urls`)
across Kitchener-Waterloo using an Apify Uber Eats Scraper Actor, fuzzy-matches them to
`~Scripts/kw_restaurants.json`, and syncs the enriched rows to Supabase `public.locations`.

Supports three workflows:
  1. Direct Apify API run across 4 KW anchor points (caches raw output locally):
       python ~Scripts/collect_apify_menus.py
  2. Ingest an existing Apify Dataset ID (if you ran any Uber Eats Actor in Apify Console):
       python ~Scripts/collect_apify_menus.py --dataset-id <DATASET_ID>
  3. Re-run matching/sync from a local JSON file (zero Apify credits):
       python ~Scripts/collect_apify_menus.py --input-file ~Scripts/apify_ubereats_raw.json

Optional flags:
  --dry-run          Preview matches and coverage stats without modifying kw_restaurants.json or Supabase
  --overwrite        Overwrite existing menu_items even if a restaurant already has some
  --max-rows <N>     Max stores per KW anchor point when running via API (default: 200)
  --actor <ID>       Override Apify Actor ID (default: borderline~uber-eats-scraper-ppr)

Requires `.env` (or environment variables):
  - apify-api-token (or APIFY_API_TOKEN)         [required for API / --dataset-id modes]
  - supabase-url (or SUPABASE_URL)               [optional, for syncing to Supabase]
  - supabase-service-role-key                    [optional, for syncing to Supabase]
"""

import argparse
import concurrent.futures
import json
import os
import re
import time
import unicodedata
import urllib.error
import urllib.parse
import urllib.request
from collect_data import haversine, norm_key
from collect_menus import check_supabase_menu_columns, fetch_supabase_locations, patch_supabase_location
from enrich_restaurants import load_env_vars

DEFAULT_ACTOR_ID = "borderline~uber-eats-scraper-ppr"

# 4 anchor addresses covering Waterloo + Kitchener delivery zones
KW_ANCHOR_ADDRESSES = [
    ("UW / University Plaza", "170 University Ave W, Waterloo, ON N2L 3E9, Canada"),
    ("Uptown Waterloo / Laurier", "75 King St S, Waterloo, ON N2J 1P2, Canada"),
    ("Downtown Kitchener", "200 King St W, Kitchener, ON N2G 4G7, Canada"),
    ("Fairview / South Kitchener", "2960 Kingsway Dr, Kitchener, ON N2C 1X1, Canada"),
]

MATCH_NOISE_WORDS = {
    "restaurant", "waterloo", "kitchener", "ontario", "canada", "cafe", "the", "and",
    "bar", "grill", "house", "kitchen", "lounge", "pub", "eatery", "inn", "express",
    "square", "plaza", "mall", "uptown", "downtown", "north", "south", "east", "west",
    "unit", "inc", "ltd", "co", "company", "cuisine", "food", "foods", "shop", "store",
    "on", "st", "rd", "ave", "blvd", "dr", "king", "university", "weber", "fairway",
}


def strip_accents(text: str) -> str:
    nfkd = unicodedata.normalize("NFKD", text or "")
    return "".join(ch for ch in nfkd if not unicodedata.combining(ch))


def normalize_name(name: str) -> str:
    s = strip_accents(name).lower()
    s = s.replace("&", " and ").replace("+", " and ")
    return re.sub(r"[^a-z0-9]", "", s)


def strip_location_suffix(name: str) -> str:
    """Uber Eats often names stores like 'Lazeez Shawarma (University Ave)' or 'Tim Hortons - King St'."""
    s = strip_accents(name or "")
    s = re.sub(r"\s*[\(\[|].*$", "", s)
    s = re.sub(r"\s+[-–—]\s+.*$", "", s)
    s = re.sub(r"\b(waterloo|kitchener|uptown|downtown|phillip square|university plaza|conestoga mall|fairview)\b", "", s, flags=re.I)
    return re.sub(r"\s+", " ", s).strip(" -–—•|:")


def name_tokens(name: str) -> set[str]:
    s = strip_accents(name or "").lower().replace("&", " and ")
    return {w for w in re.findall(r"[a-z0-9]+", s) if w not in MATCH_NOISE_WORDS and len(w) >= 2}


def smart_token_similarity(name1: str, name2: str) -> float:
    t1 = name_tokens(name1)
    t2 = name_tokens(name2)
    if not t1 or not t2:
        return 0.0
    inter = len(t1 & t2)
    jaccard = inter / len(t1 | t2)
    containment = inter / min(len(t1), len(t2))
    # Reward containment when the shorter name has >= 2 distinct tokens (e.g., "Ken Sushi" in "Ken Sushi House Phillip Square")
    if min(len(t1), len(t2)) >= 2 and containment >= 0.99:
        return max(jaccard, 0.85)
    return jaccard


def load_apify_token(env: dict[str, str]) -> str | None:
    return (
        os.getenv("APIFY_API_TOKEN")
        or env.get("apify-api-token")
        or env.get("APIFY_API_TOKEN")
    )


def apify_request(url: str, method: str = "GET", payload: dict | None = None, timeout: int = 30):
    headers = {"Accept": "application/json"}
    data = None
    if payload is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", errors="ignore").strip()
        raise RuntimeError(f"HTTP {e.code} {e.reason}: {body}" if body else str(e)) from e


def build_actor_input(
    actor_id: str,
    address: str,
    max_rows: int,
    exclude_store_uuids: list[str] | None = None,
) -> dict:
    """
    Builds an input payload tailored to common Canada-compatible Apify Uber Eats Actors.
    """
    normalized = actor_id.replace("/", "~").lower()
    if "omkar-cloud" in normalized:
        return {
            "locations": [address],
            "maxResults": max_rows,
        }
    if "lukass" in normalized:
        return {
            "address": address,
            "country": "CA",
            "maxResults": max_rows,
        }
    # Default: borderline~uber-eats-scraper-ppr (OpenAPI-verified schema)
    payload = {
        "address": address,
        "addressCountry": "CA",
        "locale": "en-CA",
        "diningMode": "DELIVERY",
        "storeType": "RESTAURANTS",
        "maxRows": max_rows,
        "getMenuCustomizations": False,
    }
    if exclude_store_uuids:
        payload["excludeStores"] = exclude_store_uuids
    return payload


def run_apify_actor_for_address(
    token: str,
    actor_id: str,
    label: str,
    address: str,
    max_rows: int,
    exclude_store_uuids: list[str] | None = None,
    poll_interval: int = 5,
    max_wait_sec: int = 900,
) -> list[dict]:
    actor_slug = actor_id.replace("/", "~")
    start_url = f"https://api.apify.com/v2/acts/{urllib.parse.quote(actor_slug)}/runs?token={urllib.parse.quote(token)}"
    actor_input = build_actor_input(actor_slug, address, max_rows, exclude_store_uuids=exclude_store_uuids)

    excluded_note = f", excluding {len(exclude_store_uuids)} already scraped" if exclude_store_uuids else ""
    print(f"   [{label}] Starting Apify Actor `{actor_slug}` (maxRows={max_rows}{excluded_note})...")
    run_resp = apify_request(start_url, method="POST", payload=actor_input, timeout=30)
    run_data = run_resp.get("data") or {}
    run_id = run_data.get("id")
    if not run_id:
        raise RuntimeError(f"Apify did not return a run ID: {run_resp}")

    status_url = f"https://api.apify.com/v2/actor-runs/{run_id}?token={urllib.parse.quote(token)}"
    started_at = time.time()
    dataset_id = run_data.get("defaultDatasetId")

    while True:
        time.sleep(poll_interval)
        poll_resp = apify_request(status_url, timeout=20)
        status_data = poll_resp.get("data") or {}
        status = status_data.get("status", "UNKNOWN")
        dataset_id = status_data.get("defaultDatasetId") or dataset_id

        if status == "SUCCEEDED":
            print(f"   [{label}] Run {run_id} SUCCEEDED (dataset: {dataset_id}).")
            break
        if status in ("FAILED", "ABORTED", "TIMED-OUT"):
            raise RuntimeError(f"Apify run {run_id} ended with status {status}.")
        elapsed = int(time.time() - started_at)
        if elapsed > max_wait_sec:
            raise TimeoutError(f"Timed out waiting for Apify run {run_id} after {elapsed}s (status={status}).")
        if elapsed % 20 < poll_interval:
            print(f"   [{label}] Still running ({status}, {elapsed}s elapsed)...")

    if not dataset_id:
        return []
    return fetch_apify_dataset(token, dataset_id)


def fetch_apify_dataset(token: str, dataset_id: str) -> list[dict]:
    url = (
        f"https://api.apify.com/v2/datasets/{urllib.parse.quote(dataset_id)}/items"
        f"?token={urllib.parse.quote(token)}&clean=true&format=json"
    )
    items = apify_request(url, timeout=60)
    return items if isinstance(items, list) else []


def extract_store_uuid(store: dict) -> str | None:
    for key in ("uuid", "storeUuid", "store_uuid", "id", "storeId"):
        val = store.get(key)
        if isinstance(val, str) and len(val) >= 16:
            return val
    return None


# --- Universal Uber Eats Store & Menu Extraction ---
def format_price(raw_price, price_string: str | None = None) -> str | None:
    if isinstance(price_string, str) and price_string.strip():
        m = re.search(r"\$\s*\d+(?:\.\d{1,2})?", price_string)
        if m:
            return m.group(0).replace(" ", "")
    if isinstance(raw_price, (int, float)) and raw_price > 0:
        val = float(raw_price)
        # Uber Eats internal payloads often store prices in cents (e.g., 1499 -> $14.99)
        if val >= 200 and val == int(val):
            val = val / 100.0
        if 0.5 <= val <= 300.0:
            return f"${val:.2f}"
    if isinstance(raw_price, str) and raw_price.strip():
        m = re.search(r"\$?\s*(\d+(?:\.\d{1,2})?)", raw_price)
        if m:
            val = float(m.group(1))
            if val >= 200 and "." not in m.group(1):
                val = val / 100.0
            if 0.5 <= val <= 300.0:
                return f"${val:.2f}"
    return None


def extract_item_fields(node: dict) -> tuple[str | None, str | None, str | None, int]:
    """Returns (dish_name, formatted_price, image_url, popularity_bonus) from a single menu item dict."""
    if node.get("isSoldOut") is True or node.get("soldOut") is True:
        return None, None, None, 0

    name = (
        node.get("title")
        or node.get("name")
        or node.get("itemName")
        or node.get("dishName")
    )
    if not isinstance(name, str):
        return None, None, None, 0
    name = re.sub(r"\s+", " ", name).strip(" -–•|:")
    if not (2 <= len(name) <= 75):
        return None, None, None, 0

    # Price could be directly on the item or inside schema.org `offers`
    raw_price = node.get("price")
    price_str = node.get("priceString") or node.get("formattedPrice") or node.get("priceTagline")
    if isinstance(price_str, dict):
        price_str = price_str.get("text")
    offers = node.get("offers")
    if raw_price is None and isinstance(offers, dict):
        raw_price = offers.get("price")
    formatted_price = format_price(raw_price, price_str if isinstance(price_str, str) else None)

    image_url = (
        node.get("imageUrl")
        or node.get("image")
        or node.get("photoUrl")
        or node.get("photo")
        or node.get("imgUrl")
    )
    if isinstance(image_url, list) and image_url:
        image_url = image_url[0]
    if isinstance(image_url, dict):
        image_url = image_url.get("url")
    if not (isinstance(image_url, str) and image_url.startswith("http")):
        image_url = None

    bonus = 0
    tags = node.get("tags") or []
    if isinstance(tags, list) and any("most liked" in str(t).lower() or "popular" in str(t).lower() for t in tags):
        bonus += 3
    sub_title = str(node.get("subsectionTitle") or "").lower()
    if "featured" in sub_title or "popular" in sub_title or "picked for you" in sub_title:
        bonus += 2

    return name, formatted_price, image_url, bonus


def extract_menu_and_photos(store: dict) -> tuple[list[str], list[str]]:
    """
    Extracts up to 12 clean menu items (prioritizing featured/most-liked items with photos and prices)
    and up to 6 real food/store photo URLs from any Apify Uber Eats Actor payload.
    """
    candidates: list[tuple[int, str, str | None]] = []  # (priority, formatted_label, img_url)
    seen_names: set[str] = set()
    food_photos: list[str] = []

    def consider_item(obj: dict, section_bonus: int = 0):
        name, price, img, bonus = extract_item_fields(obj)
        if not name:
            return
        lower = name.lower()
        # Skip non-dish utility items
        if any(skip in lower for skip in ("utensils", "cutlery", "napkin", "bag fee", "plastic fork", "extra sauce", "do not include")):
            return
        if lower in seen_names:
            return
        seen_names.add(lower)
        label = f"{name} ({price})" if price else name
        priority = bonus + section_bonus + (2 if img else 0) + (1 if price else 0)
        candidates.append((priority, label, img))

    def walk_menu_container(obj, depth: int = 0, section_bonus: int = 0):
        if depth > 6 or obj is None:
            return
        if isinstance(obj, list):
            for elem in obj:
                walk_menu_container(elem, depth + 1, section_bonus)
        elif isinstance(obj, dict):
            next_bonus = section_bonus
            cat_name = str(obj.get("catalogName") or obj.get("categoryName") or "").lower()
            if any(k in cat_name for k in ("featured", "popular", "most liked", "picked for you", "best seller")):
                next_bonus = max(next_bonus, 3)
            nested_keys = (
                "menuItems", "items", "hasMenuItem", "catalogItems",
                "menuSections", "sections", "hasMenuSection", "categories",
                "subsections", "menu", "fullMenu", "catalogSectionsMap",
            )
            found_nested = False
            for k in nested_keys:
                if k in obj and isinstance(obj[k], (list, dict)):
                    walk_menu_container(obj[k], depth + 1, next_bonus)
                    found_nested = True
            if not found_nested and (
                "price" in obj or "priceString" in obj or "formattedPrice" in obj or "priceTagline" in obj or "offers" in obj
            ):
                consider_item(obj, next_bonus)
            elif not found_nested and depth >= 2 and ("title" in obj or "name" in obj):
                payload = obj.get("payload")
                if isinstance(payload, dict):
                    walk_menu_container(payload, depth + 1, next_bonus)
                else:
                    consider_item(obj, next_bonus)
            elif "payload" in obj and isinstance(obj["payload"], dict):
                walk_menu_container(obj["payload"], depth + 1, next_bonus)
            elif "standardItemsPayload" in obj and isinstance(obj["standardItemsPayload"], dict):
                walk_menu_container(obj["standardItemsPayload"], depth + 1, next_bonus)

    for top_key in ("menuItems", "menu", "fullMenu", "menuSections", "sections", "categories", "catalogSectionsMap"):
        if top_key in store:
            walk_menu_container(store[top_key])

    # Sort so featured/most-liked items with dish photos + prices come first
    candidates.sort(key=lambda x: -x[0])
    menu_items = [label for _, label, _ in candidates[:12]]

    for _, _, img in candidates:
        if img and img not in food_photos:
            food_photos.append(img)
        if len(food_photos) >= 5:
            break

    # Fallback: include store hero/banner images if few dish photos were present
    for hero_key in ("heroImageUrls", "heroImages", "imageUrl", "image", "bannerImage"):
        val = store.get(hero_key)
        if isinstance(val, str) and val.startswith("http") and val not in food_photos:
            food_photos.append(val)
        elif isinstance(val, list):
            for entry in val:
                u = entry.get("url") if isinstance(entry, dict) else entry
                if isinstance(u, str) and u.startswith("http") and u not in food_photos:
                    food_photos.append(u)
                    break

    return menu_items, food_photos[:6]


def extract_street_number(addr: str) -> str:
    """Handles both '155 King St N' and 'Unit 105-155 King Street North'."""
    if not addr:
        return ""
    m = re.search(r"(?:unit\s*\w+\s*[-–]\s*|^#?\d+\s*[-–]\s*)?(\d{1,5})\s+[a-zA-Z]", addr, flags=re.I)
    if m:
        return m.group(1)
    m2 = re.match(r"^\s*(\d+)", addr)
    return m2.group(1) if m2 else ""


def parse_store_record(store: dict) -> dict | None:
    name = (
        store.get("title")
        or store.get("sanitizedTitle")
        or store.get("name")
        or store.get("shopName")
        or store.get("storeName")
        or ""
    )
    if not isinstance(name, str) or not name.strip():
        return None

    # Extract formatted address string from flat or nested fields
    addr = ""
    raw_addr = store.get("addressText") or store.get("address") or (store.get("location") or {}).get("address")
    if isinstance(raw_addr, str):
        addr = raw_addr
    elif isinstance(raw_addr, dict):
        parts = [
            raw_addr.get("streetAddress") or raw_addr.get("address") or "",
            raw_addr.get("addressLocality") or raw_addr.get("city") or "",
            raw_addr.get("addressRegion") or raw_addr.get("region") or "",
            raw_addr.get("postalCode") or "",
        ]
        addr = ", ".join(p for p in parts if p)

    # Extract lat/lng
    lat = store.get("latitude") or store.get("lat")
    lng = store.get("longitude") or store.get("lng") or store.get("lon")
    for container_key in ("geo", "location", "coordinates"):
        container = store.get(container_key)
        if isinstance(container, dict):
            lat = lat if lat is not None else (container.get("latitude") or container.get("lat"))
            lng = lng if lng is not None else (container.get("longitude") or container.get("lng") or container.get("lon"))

    try:
        lat = float(lat) if lat is not None else None
        lng = float(lng) if lng is not None else None
    except (TypeError, ValueError):
        lat, lng = None, None

    store_url = (
        store.get("url")
        or store.get("link")
        or store.get("restaurantUrl")
        or store.get("canonicalUrl")
    )
    if not (isinstance(store_url, str) and store_url.startswith("http")):
        slug = store.get("slug")
        uuid = extract_store_uuid(store)
        store_url = f"https://www.ubereats.com/ca/store/{slug}/{uuid}" if slug and uuid else None

    menu_items, food_photos = extract_menu_and_photos(store)
    if not menu_items and not food_photos:
        return None

    base_name = strip_location_suffix(name)
    parent_chain = store.get("parentChain") or {}
    chain_name = parent_chain.get("name") if isinstance(parent_chain, dict) else (parent_chain if isinstance(parent_chain, str) else "")

    return {
        "name": name.strip(),
        "base_name": base_name,
        "clean_name": normalize_name(base_name),
        "chain_clean": normalize_name(chain_name) if chain_name else "",
        "is_chain": bool(store.get("isChain")),
        "address": addr.strip(),
        "street_number": extract_street_number(addr),
        "lat": lat,
        "lng": lng,
        "url": store_url,
        "menu_items": menu_items,
        "food_photos": food_photos,
    }


def find_best_match(restaurant: dict, parsed_stores: list[dict]) -> tuple[dict | None, str]:
    """Returns (matched_store, match_type) where match_type is 'exact_location' or 'chain_brand'."""
    r_name = restaurant.get("name", "")
    r_base = strip_location_suffix(r_name)
    r_clean = normalize_name(r_base)
    r_addr = restaurant.get("address", "")
    r_street_num = extract_street_number(r_addr)
    r_lat = restaurant.get("latitude")
    r_lng = restaurant.get("longitude")

    best_store = None
    best_score = 0.0

    for store in parsed_stores:
        s_name = store["name"]
        s_base = store["base_name"]
        s_clean = store["clean_name"]

        sim = max(smart_token_similarity(r_name, s_name), smart_token_similarity(r_base, s_base))
        is_exact = (r_clean == s_clean) and len(r_clean) >= 3
        is_sub = (
            (len(r_clean) >= 5 and r_clean in s_clean)
            or (len(s_clean) >= 5 and s_clean in r_clean)
        )

        dist = None
        if r_lat is not None and r_lng is not None and store["lat"] is not None and store["lng"] is not None:
            dist = haversine(r_lat, r_lng, store["lat"], store["lng"])

        same_street_num = bool(r_street_num and store["street_number"] and r_street_num == store["street_number"])

        matched = False
        score = sim

        if dist is not None:
            if dist <= 200 and (is_exact or is_sub or sim >= 0.40):
                matched = True
                score += 2.2 - (dist / 300.0)
            elif dist <= 750 and (is_exact or sim >= 0.65 or (same_street_num and (is_sub or sim >= 0.35))):
                matched = True
                score += 1.6 - (dist / 1000.0)
            elif dist <= 2000 and is_exact and same_street_num:
                matched = True
                score += 1.3
        else:
            if same_street_num and (is_exact or is_sub or sim >= 0.50):
                matched = True
                score += 1.5
            elif is_exact and len(r_clean) >= 7:
                matched = True
                score += 1.0

        if matched:
            if store["menu_items"]:
                score += 0.5
            if score > best_score:
                best_score = score
                best_store = store

    if best_store:
        return best_store, "exact_location"

    # Pass 2: Same brand/chain anywhere in KW (e.g., another Tim Hortons, Subway, McDonald's, Lazeez, Starbucks)
    if len(r_clean) >= 5:
        best_chain = None
        best_chain_items = 0
        for store in parsed_stores:
            if not store["menu_items"]:
                continue
            s_clean = store["clean_name"]
            c_clean = store["chain_clean"]
            exact_brand = (
                r_clean == s_clean
                or (c_clean and r_clean == c_clean)
                or (store["is_chain"] and ((len(r_clean) >= 6 and r_clean in s_clean) or (len(s_clean) >= 6 and s_clean in r_clean)))
            )
            if exact_brand and len(store["menu_items"]) > best_chain_items:
                best_chain_items = len(store["menu_items"])
                best_chain = store
        if best_chain:
            return best_chain, "chain_brand"

    return None, ""


def propagate_within_kw_branches(restaurants: list[dict]) -> set[tuple[str, str]]:
    """
    If one KW branch of a chain already has menu_items (from website scrape or Uber Eats),
    share those menu_items with sibling KW branches of the exact same brand that are still missing menu_items.
    """
    brand_best: dict[str, dict] = {}
    for r in restaurants:
        items = r.get("menu_items") or []
        if not items:
            continue
        bkey = normalize_name(strip_location_suffix(r.get("name", "")))
        if len(bkey) < 5:
            continue
        prev = brand_best.get(bkey)
        if not prev or len(items) > len(prev.get("menu_items") or []):
            brand_best[bkey] = r

    propagated_keys: set[tuple[str, str]] = set()
    for r in restaurants:
        if r.get("menu_items"):
            continue
        bkey = normalize_name(strip_location_suffix(r.get("name", "")))
        donor = brand_best.get(bkey)
        if donor and donor is not r:
            r["menu_items"] = list(donor["menu_items"])
            propagated_keys.add(norm_key(r.get("name", ""), r.get("address", "")))
    return propagated_keys


def sync_to_supabase(restaurants: list[dict], updated_keys: set[tuple[str, str]]):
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

    print(f"Syncing {len(updated_keys)} enriched restaurants to Supabase `public.locations`...")
    db_rows = fetch_supabase_locations(supabase_url, service_key)
    row_by_key = {norm_key(r.get("name", ""), r.get("address", "")): r["id"] for r in db_rows}

    tasks = []
    for item in restaurants:
        nk = norm_key(item.get("name", ""), item.get("address", ""))
        if nk not in updated_keys:
            continue
        row_id = row_by_key.get(nk)
        if row_id:
            tasks.append((
                row_id,
                {
                    "menu_items": item.get("menu_items"),
                    "photo_urls": item.get("photo_urls") or [],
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

    print(f"[SUCCESS] Synced {updated}/{len(tasks)} updated restaurants to Supabase!")


def main():
    parser = argparse.ArgumentParser(description="Collect KW menus & food photos via Apify Uber Eats.")
    parser.add_argument("--dataset-id", help="Ingest an existing Apify dataset ID instead of starting new runs.")
    parser.add_argument("--input-file", help="Ingest a local JSON file exported from Apify (zero API credits).")
    parser.add_argument("--actor", default=None, help=f"Apify Actor ID (default: {DEFAULT_ACTOR_ID}).")
    parser.add_argument("--max-rows", type=int, default=200, help="Max stores per KW anchor address (default: 200).")
    parser.add_argument("--overwrite", action="store_true", help="Overwrite existing menu_items even if already populated.")
    parser.add_argument("--dry-run", action="store_true", help="Preview matches without writing kw_restaurants.json or Supabase.")
    args = parser.parse_args()

    script_dir = os.path.dirname(__file__)
    json_path = os.path.join(script_dir, "kw_restaurants.json")
    raw_cache_path = os.path.join(script_dir, "apify_ubereats_raw.json")

    with open(json_path, "r", encoding="utf-8") as f:
        restaurants = json.load(f)

    before_menus = sum(1 for r in restaurants if r.get("menu_items"))
    print(f"Loaded {len(restaurants)} restaurants from {json_path} ({before_menus} currently have menu_items).\n")

    env = load_env_vars()
    raw_stores: list[dict] = []

    if args.input_file:
        print(f"1. Loading Apify results from local file: {args.input_file}")
        with open(args.input_file, "r", encoding="utf-8") as f:
            raw_stores = json.load(f)
    else:
        token = load_apify_token(env)
        if not token:
            print("[!] Missing Apify API token. Add `apify-api-token=...` to `.env` or set APIFY_API_TOKEN.")
            print("    Get a free token ($5/mo recurring credit, no card) at https://console.apify.com/account/integrations")
            return

        if args.dataset_id:
            print(f"1. Fetching Apify dataset `{args.dataset_id}`...")
            raw_stores = fetch_apify_dataset(token, args.dataset_id)
        else:
            actor_id = args.actor or os.getenv("APIFY_ACTOR_ID") or env.get("apify-actor-id") or DEFAULT_ACTOR_ID
            print(f"1. Running Apify Uber Eats scrape across {len(KW_ANCHOR_ADDRESSES)} KW anchors (`{actor_id}`)...")
            seen_store_ids: set[str] = set()
            excluded_uuids: list[str] = []
            for label, addr in KW_ANCHOR_ADDRESSES:
                try:
                    batch = run_apify_actor_for_address(
                        token,
                        actor_id,
                        label,
                        addr,
                        args.max_rows,
                        exclude_store_uuids=excluded_uuids if excluded_uuids else None,
                    )
                    added = 0
                    for s in batch:
                        uuid = extract_store_uuid(s)
                        if uuid and uuid not in excluded_uuids:
                            excluded_uuids.append(uuid)
                        sid = uuid or s.get("url") or s.get("title")
                        if sid and sid in seen_store_ids:
                            continue
                        if sid:
                            seen_store_ids.add(sid)
                        raw_stores.append(s)
                        added += 1
                    print(f"   [{label}] +{added} unique stores ({len(raw_stores)} total).")
                except Exception as e:
                    print(f"   [!] Error scraping {label}: {e}")

        if raw_stores and not args.dry_run:
            with open(raw_cache_path, "w", encoding="utf-8") as f:
                json.dump(raw_stores, f, indent=2)
            print(f"   Cached {len(raw_stores)} raw Apify store records to {raw_cache_path}.\n")

    parsed_stores = [p for s in raw_stores if (p := parse_store_record(s)) is not None]
    print(f"2. Parsed {len(parsed_stores)} Uber Eats stores containing menu items or food photos.")

    exact_matches = 0
    chain_matches = 0
    menus_added = 0
    photos_added = 0
    updated_keys: set[tuple[str, str]] = set()

    for item in restaurants:
        match, match_type = find_best_match(item, parsed_stores)
        if not match:
            continue
        if match_type == "exact_location":
            exact_matches += 1
        else:
            chain_matches += 1
        changed = False

        existing_items = item.get("menu_items") or []
        new_items = match["menu_items"]
        if new_items and (args.overwrite or not existing_items or len(new_items) > len(existing_items)):
            item["menu_items"] = new_items
            if not existing_items:
                menus_added += 1
            changed = True

        # Prepend real Uber Eats food dish photos ahead of generic place photos (keep hero photo_url intact)
        existing_gallery = item.get("photo_urls") or []
        hero = item.get("photo_url")
        merged_gallery = []
        for u in ([hero] + match["food_photos"] + existing_gallery):
            if u and u not in merged_gallery:
                merged_gallery.append(u)
        merged_gallery = merged_gallery[:6]
        if merged_gallery != existing_gallery:
            item["photo_urls"] = merged_gallery
            photos_added += 1
            changed = True

        if not item.get("menu_url") and match["url"] and match_type == "exact_location":
            item["menu_url"] = match["url"]
            changed = True

        if changed:
            updated_keys.add(norm_key(item.get("name", ""), item.get("address", "")))

    # Pass 3: Propagate menus across sibling KW branches of the same brand already in kw_restaurants.json
    propagated_keys = propagate_within_kw_branches(restaurants)
    updated_keys.update(propagated_keys)

    after_menus = sum(1 for r in restaurants if r.get("menu_items"))
    still_missing = [r["name"] for r in restaurants if not r.get("menu_items")]

    print("\n3. Matching & Coverage Summary:")
    print(f"   - Exact location matches on Uber Eats: {exact_matches}/{len(restaurants)}")
    print(f"   - Chain/brand matches on Uber Eats:    {chain_matches}/{len(restaurants)}")
    print(f"   - Sibling KW branch propagations:      {len(propagated_keys)}")
    print(f"   - Restaurants with menu_items:         {before_menus} -> {after_menus} (+{after_menus - before_menus} newly populated)")
    print(f"   - Restaurants with new food photos:    {photos_added}")
    print(f"   - Still missing menu_items:            {len(still_missing)}")
    if still_missing:
        preview = ", ".join(still_missing[:10])
        suffix = f" ... (+{len(still_missing) - 10} more)" if len(still_missing) > 10 else ""
        print(f"     Examples: {preview}{suffix}")

    if args.dry_run:
        print("\n[DRY RUN] No files or Supabase rows were modified.")
        return

    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(restaurants, f, indent=2)
    print(f"\nSaved updated dataset to {json_path}.")

    if updated_keys:
        sync_to_supabase(restaurants, updated_keys)


if __name__ == "__main__":
    main()
