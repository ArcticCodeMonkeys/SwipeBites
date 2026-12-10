# AI-generated: written with Gemini (Gemini CLI / Antigravity) and reviewed by Josh.
# The requirements and plan are in ~Documentation/genai/data-collection/.
"""
Collects restaurant data across Kitchener-Waterloo using Google Places API (New)
and enriches with OpenStreetMap dietary data.
Automatically filters out any locations without valid photos or hours of operation.
"""

import concurrent.futures
import json
import math
import os
import re
import urllib.parse
import urllib.request
from enrich_restaurants import enrich_restaurant

# --- Configuration ---
def load_google_key():
    if os.getenv("GOOGLE_PLACES_API_KEY"):
        return os.getenv("GOOGLE_PLACES_API_KEY")
    for candidate in [".env", "../.env", os.path.join(os.path.dirname(__file__), "../.env")]:
        if os.path.isfile(candidate):
            with open(candidate, "r", encoding="utf-8") as f:
                for line in f:
                    line = line.strip()
                    if line.startswith("GOOGLE_PLACES_API_KEY=") or line.startswith("google-places-api-key="):
                        return line.split("=", 1)[1].strip().strip('"\'')
    return "YOUR_GOOGLE_PLACES_API_KEY"

GOOGLE_API_KEY = load_google_key()

# Expanded restaurant hubs strictly across Waterloo and Kitchener to reach 400+ unique places
KW_CENTERS = [
    # Waterloo
    ("UW / University Plaza", 43.4725, -80.5375, 1000.0),
    ("Northdale / King & Columbia", 43.4775, -80.5255, 1000.0),
    ("Wilfrid Laurier / King & University", 43.4730, -80.5245, 1000.0),
    ("Uptown Waterloo North", 43.4675, -80.5230, 1000.0),
    ("Uptown Waterloo South", 43.4620, -80.5215, 1000.0),
    ("Conestoga Mall / King St N", 43.4984, -80.5285, 1500.0),
    ("Northfield & Weber / St. Jacobs", 43.5080, -80.5420, 1800.0),
    ("The Boardwalk / Ira Needles", 43.4475, -80.5650, 1600.0),
    ("Beechwood / Erb & Fischer-Hallman", 43.4570, -80.5530, 1500.0),
    ("Laurelwood / Columbia & Fischer-Hallman", 43.4720, -80.5660, 1500.0),
    ("Bridgeport Plaza / Weber & Bridgeport", 43.4695, -80.5110, 1300.0),
    ("University & Weber / Marsland", 43.4785, -80.5145, 1200.0),
    ("Lexington & Davenport", 43.4920, -80.5050, 1500.0),
    ("Rim Park / University Ave E", 43.5020, -80.4850, 1800.0),
    # Kitchener
    ("Belmont Village / Midtown", 43.4560, -80.5090, 1200.0),
    ("Downtown Kitchener West (Victoria Park)", 43.4505, -80.4965, 1000.0),
    ("Downtown Kitchener East (King & Scott)", 43.4485, -80.4855, 1000.0),
    ("Downtown Kitchener Market", 43.4455, -80.4810, 1100.0),
    ("Victoria St N / Lackner", 43.4640, -80.4580, 1800.0),
    ("Lancaster St W / Bridge", 43.4740, -80.4910, 1500.0),
    ("Highland Hills / Highland & Westmount", 43.4350, -80.5150, 1500.0),
    ("Sunrise Shopping Centre (Ottawa & Fischer-Hallman)", 43.4175, -80.5270, 1600.0),
    ("Forest Glen / Strasburg & Block Line", 43.4125, -80.4920, 1500.0),
    ("Stanley Park Mall / Ottawa St N", 43.4430, -80.4450, 1600.0),
    ("Fairview Park Mall / Fairway Rd S", 43.4215, -80.4410, 1500.0),
    ("Fairway & Wilson / Kingsway", 43.4190, -80.4560, 1300.0),
    ("Sportsworld / King St E & Hwy 8", 43.4040, -80.4020, 1800.0),
    ("Doon / Conestoga College (Homer Watson)", 43.3910, -80.4150, 1800.0),
    ("Huron Village / Fischer-Hallman South", 43.3920, -80.5150, 1800.0),
]

# Multiple type passes per center to bypass the 20-result-per-request limit
TYPE_BATCHES = [
    ["restaurant"],
    ["cafe", "bakery", "coffee_shop", "ice_cream_shop", "dessert_shop"],
    ["fast_food_restaurant", "meal_takeaway", "pizza_restaurant", "sandwich_shop", "bar"],
]

# Supplemental Text Search queries to catch high-demand spots across the region
TEXT_SEARCH_QUERIES = [
    "best restaurants in Waterloo Ontario",
    "best restaurants in Kitchener Ontario",
    "shawarma and halal food in Waterloo Kitchener",
    "bubble tea and cafes in Waterloo Ontario",
    "sushi and ramen in Waterloo Kitchener",
    "indian restaurants in Kitchener Waterloo",
    "chinese restaurants near University of Waterloo",
    "pizza and wings in Kitchener Waterloo",
    "breakfast and brunch in Waterloo Kitchener",
    "mexican tacos and burritos in Kitchener Waterloo",
    "korean restaurants in Waterloo Kitchener",
    "vietnamese pho in Kitchener Waterloo",
]

TARGET_COUNT = 450

PRICE_MAP = {
    "PRICE_LEVEL_FREE": "Free",
    "PRICE_LEVEL_INEXPENSIVE": "$",
    "PRICE_LEVEL_MODERATE": "$$",
    "PRICE_LEVEL_EXPENSIVE": "$$$",
    "PRICE_LEVEL_VERY_EXPENSIVE": "$$$$"
}

# Non-food Google place types to filter out completely
DISALLOWED_SUBSTRINGS = {
    "center", "centre", "consultant", "bath", "lodging", "organization", "store",
    "service", "supplier", "manufacturer", "playground", "activity", "health",
    "venue", "club", "agency", "complex", "pool", "attraction", "gym", "sauna",
    "point_of_interest", "establishment", "delivery", "takeaway", "bowling",
    "butcher", "hotel", "market", "spa", "supermarket", "yoga", "grocery"
}

CUISINE_RENAME = {
    "Hamburger": "Burgers",
    "Barbecue": "BBQ",
    "Korean Barbecue": "Korean BBQ",
    "Steak House": "Steakhouse",
    "Coffee Shop": "Coffee",
    "Ice Cream Shop": "Ice Cream",
    "Donut Shop": "Donuts",
    "Noodle Shop": "Noodles",
    "Salad Shop": "Salad",
    "Pastry Shop": "Pastries",
    "Dessert Shop": "Dessert"
}

# Bounding Box for Overpass API: covers Waterloo and Kitchener
KW_BBOX = (43.38, -80.60, 43.55, -80.38)

OVERPASS_MIRRORS = [
    "https://overpass.openstreetmap.fr/api/interpreter",
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter"
]


def norm_key(name: str, address: str) -> tuple[str, str]:
    return ((name or "").strip().lower(), (address or "").strip().lower())


def has_valid_hours(hours) -> bool:
    return isinstance(hours, list) and any(isinstance(h, str) and h.strip() for h in hours)


# --- 1. Fetch Primary Data from Google Places API (Multi-Hub + Multi-Batch + Text Search) ---
def fetch_google_places(api_key: str, target_count: int = 450, existing_keys: set | None = None):
    nearby_url = "https://places.googleapis.com/v1/places:searchNearby"
    text_url = "https://places.googleapis.com/v1/places:searchText"
    headers = {
        "Content-Type": "application/json",
        "X-Goog-Api-Key": api_key,
        "X-Goog-FieldMask": (
            "places.id,places.displayName,places.formattedAddress,"
            "places.location,places.rating,places.priceLevel,places.regularOpeningHours,"
            "places.primaryType,places.types,places.photos,places.servesVegetarianFood"
        )
    }

    existing_keys = existing_keys or set()
    unique_places = {}
    seen_norm_keys = set(existing_keys)

    def add_places(places_list):
        added = 0
        for place in places_list:
            pid = place.get("id")
            name = place.get("displayName", {}).get("text", "")
            addr = place.get("formattedAddress", "")
            loc = place.get("location", {})
            photos = place.get("photos", [])
            hours = place.get("regularOpeningHours", {}).get("weekdayDescriptions")

            # Must have valid location, at least one photo reference, and hours of operation
            if not pid or not name or not addr or loc.get("latitude") is None or loc.get("longitude") is None:
                continue
            if not photos or not photos[0].get("name"):
                continue
            if not has_valid_hours(hours):
                continue

            nk = norm_key(name, addr)
            if pid not in unique_places and nk not in seen_norm_keys:
                unique_places[pid] = place
                seen_norm_keys.add(nk)
                added += 1
        return added

    total_target_new = max(0, target_count - len(existing_keys))

    for name, lat, lng, radius in KW_CENTERS:
        if len(unique_places) >= total_target_new:
            break

        hub_added = 0
        for batch_types in TYPE_BATCHES:
            if len(unique_places) >= total_target_new:
                break

            payload = {
                "includedTypes": batch_types,
                "maxResultCount": 20,
                "locationRestriction": {
                    "circle": {
                        "center": {"latitude": lat, "longitude": lng},
                        "radius": radius
                    }
                }
            }

            req = urllib.request.Request(nearby_url, data=json.dumps(payload).encode("utf-8"), headers=headers)
            try:
                with urllib.request.urlopen(req, timeout=15) as response:
                    data = json.loads(response.read().decode("utf-8"))
                    places = data.get("places", [])
                    hub_added += add_places(places)
            except Exception as e:
                print(f"   [!] Error querying searchNearby ({name}, {batch_types[0]}): {e}")

        print(
            f"   [{name}] +{hub_added} new places -> "
            f"{len(existing_keys) + len(unique_places)} total unique ({len(unique_places)} newly fetched)."
        )

    # Supplement with Text Search if still below target_count
    if len(unique_places) < total_target_new:
        for query_text in TEXT_SEARCH_QUERIES:
            if len(unique_places) >= total_target_new:
                break
            payload = {
                "textQuery": query_text,
                "maxResultCount": 20,
                "locationBias": {
                    "circle": {
                        "center": {"latitude": 43.4643, "longitude": -80.5204},
                        "radius": 15000.0
                    }
                }
            }
            req = urllib.request.Request(text_url, data=json.dumps(payload).encode("utf-8"), headers=headers)
            try:
                with urllib.request.urlopen(req, timeout=15) as response:
                    data = json.loads(response.read().decode("utf-8"))
                    places = data.get("places", [])
                    added = add_places(places)
                    print(
                        f"   [TextSearch: '{query_text}'] +{added} new -> "
                        f"{len(existing_keys) + len(unique_places)} total unique."
                    )
            except Exception as e:
                print(f"   [!] Error querying searchText ('{query_text}'): {e}")

    return list(unique_places.values())[:total_target_new]


# --- 2. Fetch Dietary Flags from OpenStreetMap (Broadened Query) ---
def fetch_osm_dietary_data(bbox):
    min_lat, min_lon, max_lat, max_lon = bbox
    query = f"""
    [out:json][timeout:25];
    (
      nwr["diet:halal"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["diet:vegan"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["diet:vegetarian"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["diet:gluten_free"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["diet:kosher"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["halal"="yes"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["vegetarian"="yes"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["vegan"="yes"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["gluten_free"="yes"]({min_lat},{min_lon},{max_lat},{max_lon});
      nwr["cuisine"~"halal|vegetarian|vegan|kosher",i]({min_lat},{min_lon},{max_lat},{max_lon});
    );
    out center tags qt;
    """
    data = urllib.parse.urlencode({"data": query}).encode("utf-8")
    headers = {
        "Content-Type": "application/x-www-form-urlencoded",
        "User-Agent": "SwipeBitesApp/1.0 (University of Waterloo Student Project; contact: student@uwaterloo.ca)"
    }

    for mirror in OVERPASS_MIRRORS:
        try:
            print(f"   Querying Overpass mirror: {mirror} ...")
            req = urllib.request.Request(mirror, data=data, headers=headers)
            with urllib.request.urlopen(req, timeout=20) as response:
                result = json.loads(response.read().decode("utf-8"))
                elements = result.get("elements", [])
                if elements:
                    print(f"   Successfully fetched {len(elements)} dietary elements from {mirror}.")
                    return elements
        except Exception as e:
            print(f"   [!] Mirror {mirror} failed ({e}), trying next mirror...")

    print("[!] All Overpass mirrors failed or timed out.")
    return []


# --- Helpers: Geospatial & Token Fuzzy Matching ---
def haversine(lat1, lon1, lat2, lon2):
    R = 6371000  # meters
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlambda = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2)**2 + math.cos(phi1) * math.cos(phi2) * math.sin(dlambda / 2)**2
    return 2 * R * math.atan2(math.sqrt(a), math.sqrt(1 - a))


NOISE_WORDS = {
    "restaurant", "waterloo", "kitchener", "cafe", "the", "and", "bar", "grill",
    "house", "kitchen", "lounge", "pub", "eatery", "inn", "express", "square", "plaza"
}

def clean_name(name: str) -> str:
    return re.sub(r'[^a-z0-9]', '', (name or "").lower())

def token_similarity(name1: str, name2: str) -> float:
    t1 = {w for w in re.findall(r'[a-z0-9]+', (name1 or "").lower()) if w not in NOISE_WORDS}
    t2 = {w for w in re.findall(r'[a-z0-9]+', (name2 or "").lower()) if w not in NOISE_WORDS}
    if not t1 or not t2:
        return 0.0
    return len(t1 & t2) / len(t1 | t2)


# --- Photo URL Resolution ---
def resolve_photo_url(api_key: str, photo_name: str, max_width: int = 800) -> str | None:
    """
    Calls the Google Places photo media endpoint and follows the redirect
    to get the public lh3.googleusercontent.com URL.
    """
    if not photo_name:
        return None
    url = (
        f"https://places.googleapis.com/v1/{photo_name}/media"
        f"?maxWidthPx={max_width}&skipHttpRedirect=true&key={api_key}"
    )
    req = urllib.request.Request(url)
    try:
        with urllib.request.urlopen(req, timeout=12) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            return data.get("photoUri")
    except Exception as e:
        print(f"      [!] Failed to resolve photo for {photo_name}: {e}")
        return None


# --- 3. Parse and Merge Data ---
def process_and_merge(google_places, osm_elements, api_key: str = "", existing_cdn_by_key: dict | None = None):
    existing_cdn_by_key = existing_cdn_by_key or {}
    osm_restaurants = []
    for elem in osm_elements:
        tags = elem.get("tags", {})
        dietary_flags = set()

        if tags.get("diet:halal") in ["yes", "only"] or tags.get("halal") == "yes":
            dietary_flags.add("halal")
        if tags.get("diet:vegetarian") in ["yes", "only"] or tags.get("vegetarian") == "yes":
            dietary_flags.add("vegetarian")
        if tags.get("diet:vegan") in ["yes", "only"] or tags.get("vegan") == "yes":
            dietary_flags.add("vegan")
            dietary_flags.add("vegetarian")
        if tags.get("diet:gluten_free") in ["yes", "only"] or tags.get("gluten_free") == "yes":
            dietary_flags.add("gluten-free")
        if tags.get("diet:kosher") in ["yes", "only"] or tags.get("kosher") == "yes":
            dietary_flags.add("kosher")

        cuisine_val = tags.get("cuisine", "").lower()
        if "halal" in cuisine_val:
            dietary_flags.add("halal")
        if "vegan" in cuisine_val:
            dietary_flags.add("vegan")
            dietary_flags.add("vegetarian")
        if "vegetarian" in cuisine_val:
            dietary_flags.add("vegetarian")
        if "kosher" in cuisine_val:
            dietary_flags.add("kosher")

        lat = elem.get("lat") or (elem.get("center", {}).get("lat"))
        lon = elem.get("lon") or (elem.get("center", {}).get("lon"))
        name = tags.get("name", "")

        if lat and lon and name:
            osm_restaurants.append({
                "name": name,
                "clean_name": clean_name(name),
                "lat": float(lat),
                "lon": float(lon),
                "dietary_flags": list(dietary_flags)
            })

    # Pre-resolve photo URLs concurrently for newly fetched places
    photo_tasks = {}
    for idx, place in enumerate(google_places):
        name = place.get("displayName", {}).get("text", "")
        addr = place.get("formattedAddress", "")
        nk = norm_key(name, addr)
        if nk in existing_cdn_by_key:
            continue
        photos = place.get("photos", [])
        if photos and photos[0].get("name"):
            photo_tasks[idx] = photos[0]["name"]

    resolved_photos = {}
    if photo_tasks:
        print(f"   Resolving {len(photo_tasks)} new photo URLs in parallel...")
        with concurrent.futures.ThreadPoolExecutor(max_workers=10) as executor:
            future_to_idx = {
                executor.submit(resolve_photo_url, api_key, pname): idx
                for idx, pname in photo_tasks.items()
            }
            done_count = 0
            for future in concurrent.futures.as_completed(future_to_idx):
                idx = future_to_idx[future]
                resolved_photos[idx] = future.result()
                done_count += 1
                if done_count % 50 == 0 or done_count == len(photo_tasks):
                    print(f"      Resolved {done_count}/{len(photo_tasks)} photos...")

    final_locations = []
    matched_count = 0

    for idx, place in enumerate(google_places):
        name = place.get("displayName", {}).get("text", "")
        addr = place.get("formattedAddress", "")
        loc = place.get("location", {})
        g_lat = loc.get("latitude")
        g_lng = loc.get("longitude")
        raw_types = place.get("types", [])

        # Filter out non-food types and clean cuisine names
        cuisine_tags = []
        for t in raw_types:
            t_lower = t.lower()
            if any(sub in t_lower for sub in DISALLOWED_SUBSTRINGS):
                continue
            if t_lower in ["restaurant", "food", "meal", "diner"]:
                continue
            tag = t.replace("_restaurant", "").replace("_", " ").title()
            tag = CUISINE_RENAME.get(tag, tag)
            if tag not in cuisine_tags and tag not in ["Vegetarian", "Halal", "Vegan"]:
                cuisine_tags.append(tag)

        # Fallback if all types were generic: add primary type
        if not cuisine_tags:
            primary = place.get("primaryType", "")
            if primary and primary not in ["restaurant", "food", "point_of_interest", "establishment"]:
                clean_primary = primary.replace("_restaurant", "").replace("_", " ").title()
                if not any(sub in clean_primary.lower() for sub in DISALLOWED_SUBSTRINGS):
                    cuisine_tags.append(CUISINE_RENAME.get(clean_primary, clean_primary))

        flags = set()

        # 1. Google Places Native Dietary Flags
        if place.get("servesVegetarianFood") is True:
            flags.add("vegetarian")
        if "halal_restaurant" in raw_types:
            flags.add("halal")
        if "vegan_restaurant" in raw_types:
            flags.add("vegan")
            flags.add("vegetarian")
        if "vegetarian_restaurant" in raw_types:
            flags.add("vegetarian")

        # 2. Strict & Token-Based Matching with OSM (within 100m, high similarity)
        c_name = clean_name(name)
        for osm in osm_restaurants:
            dist = haversine(g_lat, g_lng, osm["lat"], osm["lon"])
            if dist < 100:
                sim = token_similarity(name, osm["name"])
                is_sub = (len(c_name) > 5 and c_name in osm["clean_name"]) or (len(osm["clean_name"]) > 5 and osm["clean_name"] in c_name)
                if sim >= 0.50 or is_sub:
                    flags.update(osm["dietary_flags"])

        # 3. Known KW Cuisine & Keyword Heuristics
        lower_name = name.lower()
        if "shawarma" in lower_name or "halal" in lower_name:
            flags.add("halal")
        if "vegetarian" in lower_name:
            flags.add("vegetarian")
        if "vegan" in lower_name:
            flags.add("vegan")
            flags.add("vegetarian")
        if "Indian" in cuisine_tags or "indian" in lower_name:
            flags.add("vegetarian")

        nk = norm_key(name, addr)
        photo_url = existing_cdn_by_key.get(nk) or resolved_photos.get(idx)

        # AUTOMATIC FILTER: Skip any restaurant if it has no resolved image
        if not photo_url:
            continue

        # Extract price_level, rating, hours_of_operation
        raw_price = place.get("priceLevel")
        price_level = PRICE_MAP.get(raw_price)

        rating = place.get("rating")
        if rating is not None:
            rating = round(float(rating), 1)

        hours = place.get("regularOpeningHours", {}).get("weekdayDescriptions")
        # AUTOMATIC FILTER: Skip any restaurant without hours of operation
        if not has_valid_hours(hours):
            continue

        record = enrich_restaurant({
            "name": name,
            "photo_url": photo_url,
            "address": addr,
            "latitude": g_lat,
            "longitude": g_lng,
            "price_level": price_level,
            "rating": rating,
            "hours_of_operation": hours,
            "cuisine_tags": cuisine_tags[:4],
            "dietary_flags": sorted(list(flags))
        })

        if record["dietary_flags"]:
            matched_count += 1

        final_locations.append(record)

    pct = round(100 * matched_count / len(final_locations), 1) if final_locations else 0
    print(f"   Enriched {matched_count} out of {len(final_locations)} new restaurants with dietary flags ({pct}% coverage).")
    return final_locations


def main():
    output_path = os.path.join(os.path.dirname(__file__), "kw_restaurants.json")
    existing_records = []
    existing_keys = set()
    existing_cdn_by_key = {}

    if os.path.isfile(output_path):
        with open(output_path, "r", encoding="utf-8") as f:
            raw_existing = json.load(f)
        # Ensure only records with valid photo_url and hours_of_operation are loaded
        existing_records = [
            r for r in raw_existing
            if r.get("photo_url") and has_valid_hours(r.get("hours_of_operation"))
        ]
        for item in existing_records:
            nk = norm_key(item.get("name", ""), item.get("address", ""))
            existing_keys.add(nk)
            purl = item.get("photo_url") or ""
            if "lh3.googleusercontent.com" in purl:
                existing_cdn_by_key[nk] = purl
        print(f"0. Loaded {len(existing_records)} existing restaurants from {output_path} (all with valid photos and hours).\n")

    print(f"1. Fetching additional restaurants from Google Places across {len(KW_CENTERS)} hubs (target: {TARGET_COUNT}+ total)...")
    google_places = fetch_google_places(GOOGLE_API_KEY, TARGET_COUNT, existing_keys=existing_keys)
    print(f"   Collected {len(google_places)} new unique places from Google ({len(existing_records) + len(google_places)} total).\n")

    print("2. Fetching OpenStreetMap Overpass dietary data...")
    osm_elements = fetch_osm_dietary_data(KW_BBOX)
    print(f"   Found {len(osm_elements)} dietary elements from OSM.\n")

    print("3. Matching and merging datasets with clean cuisine tags and dietary flags...")
    new_records = process_and_merge(
        google_places,
        osm_elements,
        api_key=GOOGLE_API_KEY,
        existing_cdn_by_key=existing_cdn_by_key,
    )

    combined = [enrich_restaurant(r) for r in existing_records] + new_records
    # Final assertion: filter out any entry without a valid photo_url or hours_of_operation
    combined = [
        r for r in combined
        if r.get("photo_url") and has_valid_hours(r.get("hours_of_operation"))
    ]

    with open(output_path, "w", encoding="utf-8") as f:
        json.dump(combined, f, indent=2)

    print(f"\nSuccessfully saved {len(combined)} total restaurants (all with valid photos and hours) to {output_path}!")


if __name__ == "__main__":
    main()
