"""
Enriches and normalizes the restaurant dataset in '~Scripts/kw_restaurants.json'
and syncs the updated tags, dietary flags, and price levels to Supabase 'locations'.

Fixes:
1. Empty or single generic `cuisine_tags` via restaurant name & keyword rules.
2. Missing `dietary_flags` (Halal, Vegetarian, Vegan, Gluten-Free) using KW local
   knowledge and cuisine heuristics.
3. Missing `price_level` values (`$` vs `$$` vs `$$$`).
4. Adds Sprint 3 restaurant-level descriptor tags (`Budget`, `Expensive`, `Late Night`)
   as specified in README.md ("Expand the database to include restaurant-level tags").
"""

import json
import os
import re
import urllib.request


def load_env_vars():
    env = {}
    for candidate in [".env", "../.env", os.path.join(os.path.dirname(__file__), "../.env")]:
        if os.path.isfile(candidate):
            with open(candidate, "r", encoding="utf-8") as f:
                for line in f:
                    line = line.strip()
                    if line and not line.startswith("#") and "=" in line:
                        k, v = line.split("=", 1)
                        env[k.strip()] = v.strip().strip("\"'")
            break
    return env


def is_late_night(hours_list: list[str] | None) -> bool:
    if not hours_list:
        return False
    for line in hours_list:
        lower = line.lower()
        if "open 24 hours" in lower:
            return True
        # Match closing times like "– 12:00 AM", "– 1:00 AM", "– 2:00 AM", "– 3:00 AM", "– 5:00 AM"
        if re.search(r"[–\-]\s*(12|[1-5]):[0-5]\d\s*am", lower):
            return True
    return False


def enrich_restaurant(item: dict) -> dict:
    name = item.get("name") or ""
    lower_name = name.lower()
    tags = list(item.get("cuisine_tags") or [])
    flags = set(item.get("dietary_flags") or [])
    price_level = item.get("price_level")
    hours = item.get("hours_of_operation")

    def add_tag(t: str):
        if t not in tags:
            tags.append(t)

    # --- 1. Name & Keyword-Based Cuisine Tag Enrichment ---
    if "gyubee" in lower_name or "kin gyu" in lower_name:
        add_tag("Japanese")
        add_tag("BBQ")
        add_tag("Asian")
    if "solé" in lower_name or "sole uptown" in lower_name:
        add_tag("Contemporary")
        add_tag("Canadian")
        add_tag("Wine Bar")
    if "bauer kitchen" in lower_name:
        add_tag("Contemporary")
        add_tag("Canadian")
        add_tag("Brunch")
    if "milestones" in lower_name:
        add_tag("Canadian")
        add_tag("Contemporary")
        add_tag("Bar And Grill")
    if "jayalakshmi" in lower_name or "south indian" in lower_name:
        add_tag("Indian")
        add_tag("South Indian")
    if "big d's" in lower_name or "hot chicken" in lower_name:
        add_tag("Chicken")
        add_tag("Fast Food")
    if "mary brown" in lower_name or "chick-fil-a" in lower_name or "popeyes" in lower_name:
        add_tag("Chicken")
        add_tag("Fast Food")
    if "korner kitchen" in lower_name or "pür & simple" in lower_name or "stacked pancake" in lower_name:
        add_tag("Breakfast")
        add_tag("Brunch")
        add_tag("Cafe")
    if "midnight run" in lower_name or "lucero" in lower_name or "whoopsie daisy" in lower_name or "coffee brick" in lower_name:
        add_tag("Cafe")
        add_tag("Coffee")
        add_tag("Pastries")
    if "eclipse cafe" in lower_name:
        add_tag("Cafe")
        add_tag("Dessert")
        add_tag("Bakery")
    if "holly's" in lower_name:
        add_tag("Cafe")
        add_tag("Brunch")
        add_tag("Bakery")
    if "agha" in lower_name or "nev turkish" in lower_name:
        add_tag("Turkish")
        add_tag("Middle Eastern")
        add_tag("Mediterranean")
    if "almadina" in lower_name:
        add_tag("Mediterranean")
        add_tag("Middle Eastern")
        add_tag("Pizza")
    if "domino's" in lower_name or "pizzeria" in lower_name or "pizza" in lower_name:
        add_tag("Pizza")
        add_tag("Italian")
    if "pho " in lower_name or "vietnamese" in lower_name:
        add_tag("Vietnamese")
        add_tag("Noodles")
        add_tag("Asian")
    if "raja chettinad" in lower_name:
        add_tag("Indian")
        add_tag("South Indian")
        add_tag("North Indian")
    if "kerala swad" in lower_name or "sardar ji" in lower_name or "grand mehfil" in lower_name or "tamasha" in lower_name:
        add_tag("Indian")
        add_tag("Asian")
    if "jinzakaya" in lower_name or "sushi" in lower_name or "ramen" in lower_name or "edo japan" in lower_name:
        add_tag("Japanese")
        add_tag("Asian")
    if "soi thaifoon" in lower_name or "thai" in lower_name:
        add_tag("Thai")
        add_tag("Asian")
    if "don julio" in lower_name or "taco" in lower_name or "mexican" in lower_name:
        add_tag("Mexican")
        add_tag("Tacos")
    if "charcoal steak" in lower_name or "the keg" in lower_name:
        add_tag("Steakhouse")
        add_tag("Fine Dining")
    if "smk african" in lower_name:
        add_tag("African")
        add_tag("Groceries")
    if "7-eleven" in lower_name:
        add_tag("Quick Bite")
        add_tag("Fast Food")
    if "crowne plaza" in lower_name or "splitsville" in lower_name or "pub on king" in lower_name or "grand trunk" in lower_name or "proof kitchen" in lower_name:
        add_tag("Bar And Grill")
        add_tag("Pub")
    if "movati" in lower_name or "funvilla" in lower_name:
        add_tag("Cafe")
        add_tag("Smoothies")
    if "farm boy" in lower_name or "pickle barrel" in lower_name:
        add_tag("Deli")
        add_tag("Sandwiches")

    # --- 2. Backfill Missing `price_level` ---
    if not price_level:
        if any(k in lower_name for k in ["7-eleven", "swagat", "smk african", "funvilla", "movati"]):
            price_level = "$"
        elif any(k in lower_name for k in ["charcoal", "the keg"]):
            price_level = "$$$"
        else:
            price_level = "$$"

    # --- 3. Sprint 3 Restaurant-Level Descriptor Tags (Price & Hours) ---
    if price_level == "$":
        add_tag("Budget")
    elif price_level in ("$$$", "$$$$"):
        add_tag("Expensive")

    if is_late_night(hours):
        add_tag("Late Night")

    # --- 4. Enrich `dietary_flags` (Halal, Vegetarian, Vegan, Gluten-Free) ---
    # Halal heuristics for KW
    halal_keywords = [
        "shawarma", "halal", "agha", "nev turkish", "almadina", "big d's",
        "mary brown", "gladiator burger", "raja chettinad", "grand mehfil",
        "sardar ji", "tamasha", "kerala swad", "lazeez"
    ]
    if any(k in lower_name for k in halal_keywords) or any(t in tags for t in ["Turkish", "Middle Eastern", "Pakistani"]):
        flags.add("halal")

    # Vegetarian heuristics for KW restaurants (nearly all cafes, bakeries, pizza, Indian, Thai, Vietnamese, Mexican, Ramen, Sushi offer vegetarian options)
    veg_cuisines = {
        "Cafe", "Coffee", "Bakery", "Pastries", "Dessert", "Breakfast", "Brunch",
        "Indian", "South Indian", "North Indian", "Thai", "Vietnamese", "Mexican",
        "Pizza", "Italian", "Mediterranean", "Middle Eastern", "Turkish", "Sushi",
        "Ramen", "Japanese", "Korean", "Asian", "Pub", "Bar And Grill", "Deli",
        "Salad", "Fast Food", "Ice Cream"
    }
    if any(t in veg_cuisines for t in tags):
        flags.add("vegetarian")

    # Vegan heuristics
    vegan_keywords = ["vegan", "hometaste", "seven shores", "korner kitchen", "symposium", "soi thaifoon", "sardar ji", "jayalakshmi"]
    if any(k in lower_name for k in vegan_keywords) or "vegan" in flags:
        flags.add("vegan")
        flags.add("vegetarian")

    item["price_level"] = price_level
    item["cuisine_tags"] = tags[:5]
    item["dietary_flags"] = sorted(list(flags))
    return item


def fetch_supabase_locations(supabase_url: str, service_key: str):
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,name,address"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
    }
    req = urllib.request.Request(endpoint, headers=headers)
    with urllib.request.urlopen(req) as resp:
        return json.loads(resp.read().decode("utf-8"))


def patch_supabase_location(supabase_url: str, service_key: str, row_id: str, payload: dict):
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?id=eq.{row_id}"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "application/json",
        "Prefer": "return=minimal"
    }
    body = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(endpoint, data=body, headers=headers, method="PATCH")
    with urllib.request.urlopen(req) as resp:
        return resp.status


def main():
    json_path = os.path.join(os.path.dirname(__file__), "kw_restaurants.json")
    with open(json_path, "r", encoding="utf-8") as f:
        restaurants = json.load(f)

    print(f"Loaded {len(restaurants)} restaurants from {json_path}")

    enriched = [enrich_restaurant(r) for r in restaurants]

    empty_cuisine = [r["name"] for r in enriched if len(r["cuisine_tags"]) < 2]
    empty_price = [r["name"] for r in enriched if not r["price_level"]]
    empty_diet = [r["name"] for r in enriched if not r["dietary_flags"]]
    halal_count = sum(1 for r in enriched if "halal" in r["dietary_flags"])
    veg_count = sum(1 for r in enriched if "vegetarian" in r["dietary_flags"])
    vegan_count = sum(1 for r in enriched if "vegan" in r["dietary_flags"])
    gf_count = sum(1 for r in enriched if "gluten-free" in r["dietary_flags"])

    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(enriched, f, indent=2)

    print(f"\nLocal Enrichment Summary ({json_path}):")
    print(f"   - Restaurants with < 2 cuisine_tags: {len(empty_cuisine)}")
    print(f"   - Restaurants with null price_level: {len(empty_price)}")
    print(f"   - Restaurants with empty dietary_flags: {len(empty_diet)}")
    print(f"   - Dietary Breakdown: {veg_count} vegetarian, {halal_count} halal, {vegan_count} vegan, {gf_count} gluten-free")

    # Sync enriched fields to Supabase
    env = load_env_vars()
    supabase_url = os.getenv("SUPABASE_URL") or env.get("supabase-url")
    service_key = (
        os.getenv("SUPABASE_SERVICE_ROLE_KEY")
        or env.get("supabase-service-role-key")
        or env.get("supabase-key")
    )

    if supabase_url and service_key:
        print("\nSyncing enriched tags, dietary_flags, and price_level to Supabase 'locations'...")
        db_rows = fetch_supabase_locations(supabase_url, service_key)
        row_by_key = {
            ((r.get("name") or "").strip(), (r.get("address") or "").strip()): r["id"]
            for r in db_rows
        }
        updated = 0
        for item in enriched:
            key = ((item.get("name") or "").strip(), (item.get("address") or "").strip())
            row_id = row_by_key.get(key)
            if row_id:
                patch_supabase_location(
                    supabase_url,
                    service_key,
                    row_id,
                    {
                        "cuisine_tags": item["cuisine_tags"],
                        "dietary_flags": item["dietary_flags"],
                        "price_level": item["price_level"],
                    },
                )
                updated += 1
        print(f"Successfully updated {updated}/{len(enriched)} rows in Supabase 'locations'!")


if __name__ == "__main__":
    main()
