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

# Major restaurant hubs across Kitchener-Waterloo to reach 100+ unique places
KW_CENTERS = [
    ("UW / University Plaza", 43.4735, -80.5365),
    ("Uptown Waterloo", 43.4650, -80.5224),
    ("Downtown Kitchener", 43.4516, -80.4925),
    ("Conestoga Mall area", 43.4984, -80.5285),
    ("The Boardwalk area", 43.4475, -80.5650),
    ("Belmont Village / Midtown", 43.4560, -80.5090),
    ("King & Columbia / Northdale", 43.4780, -80.5250),
    ("Fairway / Fairview Mall", 43.4215, -80.4410),
    ("Highland / Westmount", 43.4350, -80.5100),
]

TARGET_COUNT = 100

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

# Bounding Box for Overpass API: (min_lat, min_lon, max_lat, max_lon)
KW_BBOX = (43.40, -80.60, 43.55, -80.40)

# Overpass API Mirrors (openstreetmap.fr is fastest and most reliable for regional queries)
OVERPASS_MIRRORS = [
    "https://overpass.openstreetmap.fr/api/interpreter",
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter"
]


# --- 1. Fetch Primary Data from Google Places API (Multi-Hub Search) ---
def fetch_google_places(api_key: str, target_count: int = 100):
    url = "https://places.googleapis.com/v1/places:searchNearby"
    headers = {
        "Content-Type": "application/json",
        "X-Goog-Api-Key": api_key,
        "X-Goog-FieldMask": (
            "places.id,places.displayName,places.formattedAddress,"
            "places.location,places.rating,places.priceLevel,places.regularOpeningHours,"
            "places.primaryType,places.types,places.photos,places.servesVegetarianFood"
        )
    }

    unique_places = {}

    for name, lat, lng in KW_CENTERS:
        if len(unique_places) >= target_count:
            break

        payload = {
            "includedTypes": ["restaurant", "fast_food_restaurant", "cafe"],
            "maxResultCount": 20,
            "locationRestriction": {
                "circle": {
                    "center": {"latitude": lat, "longitude": lng},
                    "radius": 1500.0
                }
            }
        }

        req = urllib.request.Request(url, data=json.dumps(payload).encode("utf-8"), headers=headers)
        try:
            with urllib.request.urlopen(req) as response:
                data = json.loads(response.read().decode("utf-8"))
                places = data.get("places", [])
                for place in places:
                    pid = place.get("id")
                    if pid and pid not in unique_places:
                        unique_places[pid] = place
                print(f"   [{name}] Fetched {len(places)} places -> {len(unique_places)} total unique so far.")
        except Exception as e:
            print(f"[!] Error querying Google Places API for {name}: {e}")

    return list(unique_places.values())[:target_count]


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
    url = (
        f"https://places.googleapis.com/v1/{photo_name}/media"
        f"?maxWidthPx={max_width}&skipHttpRedirect=true&key={api_key}"
    )
    req = urllib.request.Request(url)
    try:
        with urllib.request.urlopen(req) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            return data.get("photoUri")
    except Exception as e:
        print(f"      [!] Failed to resolve photo for {photo_name}: {e}")
        return None


# --- 3. Parse and Merge Data ---
def process_and_merge(google_places, osm_elements, api_key: str = ""):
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

    final_locations = []
    matched_count = 0

    for place in google_places:
        name = place.get("displayName", {}).get("text", "")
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

        # 2. Strict & Token-Based Matching with OSM
        c_name = clean_name(name)
        for osm in osm_restaurants:
            dist = haversine(g_lat, g_lng, osm["lat"], osm["lon"])
            if dist < 350:
                sim = token_similarity(name, osm["name"])
                is_sub = (len(c_name) > 3 and c_name in osm["clean_name"]) or (len(osm["clean_name"]) > 3 and osm["clean_name"] in c_name)
                if sim >= 0.25 or is_sub:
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

        photo_name = place.get("photos", [{}])[0].get("name")
        photo_url = None
        if photo_name:
            photo_url = resolve_photo_url(api_key, photo_name)

        # Extract price_level, rating, hours_of_operation
        raw_price = place.get("priceLevel")
        price_level = PRICE_MAP.get(raw_price)

        rating = place.get("rating")
        if rating is not None:
            rating = round(float(rating), 1)

        hours = place.get("regularOpeningHours", {}).get("weekdayDescriptions")

        record = enrich_restaurant({
            "name": name,
            "photo_url": photo_url,
            "address": place.get("formattedAddress"),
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

    print(f"   Enriched {matched_count} out of {len(final_locations)} restaurants with dietary flags ({matched_count}% coverage).")
    return final_locations


def main():
    print(f"1. Fetching {TARGET_COUNT} restaurants from Google Places across KW hubs...")
    google_places = fetch_google_places(GOOGLE_API_KEY, TARGET_COUNT)
    print(f"   Collected {len(google_places)} unique places from Google.\n")

    print("2. Fetching OpenStreetMap Overpass dietary data...")
    osm_elements = fetch_osm_dietary_data(KW_BBOX)
    print(f"   Found {len(osm_elements)} dietary elements from OSM.\n")

    print("3. Matching and merging datasets with clean cuisine tags and dietary flags...")
    print("   (Resolving photo URLs to public CDN links — this may take a moment)\n")
    merged_data = process_and_merge(google_places, osm_elements, api_key=GOOGLE_API_KEY)

    output_path = os.path.join(os.path.dirname(__file__), "kw_restaurants.json")
    with open(output_path, "w", encoding="utf-8") as f:
        json.dump(merged_data, f, indent=2)

    print(f"\nSuccessfully saved {len(merged_data)} restaurants to {output_path}!")


if __name__ == "__main__":
    main()
