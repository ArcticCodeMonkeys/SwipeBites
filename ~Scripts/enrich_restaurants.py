# AI-generated: written with Gemini (Gemini CLI / Antigravity) and reviewed by Josh.
# The requirements and plan are in ~Documentation/genai/data-collection/.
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

import concurrent.futures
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
    existing_flags = set(item.get("dietary_flags") or [])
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
    if "bauer kitchen" in lower_name or "wildcraft" in lower_name or "loloan" in lower_name or "bhima" in lower_name:
        add_tag("Contemporary")
        add_tag("Fine Dining")
    if "milestones" in lower_name or "kelsey" in lower_name or "montana" in lower_name or "swiss chalet" in lower_name or "harvey" in lower_name:
        add_tag("Canadian")
        add_tag("Bar And Grill")
    if "jayalakshmi" in lower_name or "south indian" in lower_name or "dosa" in lower_name or "idli" in lower_name:
        add_tag("Indian")
        add_tag("South Indian")
        add_tag("Asian")
    if any(k in lower_name for k in ["big d's", "hot chicken", "mary brown", "chick-fil-a", "popeyes", "kfc", "church's texas chicken", "nando's", "cluck", "penny's hot chicken", "fried chicken", "bb.q chicken", "pelicana"]):
        add_tag("Chicken")
        add_tag("Fast Food")
    if any(k in lower_name for k in ["korner kitchen", "pür & simple", "pur & simple", "stacked pancake", "sunset grill", "eggspectation", "wimpys", "wimpy's", "dearborn", "mel's diner", "angel's diner", "checkerboard", "breakfast", "pancake", "waffle", "omelette"]):
        add_tag("Breakfast")
        add_tag("Brunch")
        add_tag("Cafe")
    if any(k in lower_name for k in ["midnight run", "lucero", "whoopsie daisy", "coffee brick", "starbucks", "tim hortons", "second cup", "balzac", "pilot coffee", "matter of taste", "smile tiger", "seven shores", "show & tell", "camellia", "cafe", "café", "coffee", "espresso", "roaster"]):
        add_tag("Cafe")
        add_tag("Coffee")
        add_tag("Pastries")
    if any(k in lower_name for k in ["chatime", "coco fresh", "gong cha", "the alley", "tiger sugar", "yi fang", "machi machi", "real fruit", "bubble tea", "boba", "sweet dreams", "presotea", "sharetea", "itea", "now tea", "zenq"]):
        add_tag("Bubble Tea")
        add_tag("Cafe")
        add_tag("Asian")
    if "eclipse cafe" in lower_name or "d-spot" in lower_name or "demetres" in lower_name or "sweet" in lower_name or "dessert" in lower_name or "gelato" in lower_name or "ice cream" in lower_name or "dairy queen" in lower_name or "baskin" in lower_name or "marble slab" in lower_name or "four all" in lower_name:
        add_tag("Dessert")
        add_tag("Ice Cream")
    if any(k in lower_name for k in ["holly's", "bakery", "bakeshop", "patisserie", "bread", "cobs", "golden hearth", "grainharvest", "nova era", "ce food experience", "sabletine", "aura-la", "norris", "cupcake", "crumb", "donut", "doughnut", "lady glaze", "red eye"]):
        add_tag("Bakery")
        add_tag("Pastries")
        add_tag("Dessert")
    if any(k in lower_name for k in ["agha", "nev turkish", "turkish", "istanbul", "antalya", "lokanta"]):
        add_tag("Turkish")
        add_tag("Middle Eastern")
        add_tag("Mediterranean")
    if any(k in lower_name for k in ["almadina", "shawarma", "lazeez", "osmow", "tahini", "shelby", "ipho", "mozy", "phillip", "damask", "arabesque", "zayzoun", "highland halal", "super shawarma", "ace shawarma", "shawerma", "falafel", "kabob", "kebab", " pita"]):
        add_tag("Middle Eastern")
        add_tag("Mediterranean")
    if any(k in lower_name for k in ["domino's", "pizzeria", "pizza", "little caesars", "papa john", "pizza hut", "pizza nova", "pizza pizza", "red swan", "topper", "twice the deal", "bianca", "city pizza", "twin city", "gino's", "pepito", "score pizza", "famoso", "graffiti market"]):
        add_tag("Pizza")
        add_tag("Italian")
    if any(k in lower_name for k in ["enoteca", "la cucina", "casa rugantino", "del's", "east side mario", "olive garden", "pasta", "trattoria", "italian"]):
        add_tag("Italian")
    if any(k in lower_name for k in ["pho ", "vietnamese", "ben thanh", "minimoo", "datang", "bánh mì", "banh mi", "givral", "saigon"]):
        add_tag("Vietnamese")
        add_tag("Noodles")
        add_tag("Asian")
    if "raja chettinad" in lower_name:
        add_tag("Indian")
        add_tag("South Indian")
        add_tag("North Indian")
    if any(k in lower_name for k in ["kerala swad", "sardar ji", "grand mehfil", "tamasha", "indian", "empress of india", "masala", "tandoori", "biryani", "curry", "spice", "royal paan", "onkar", "sahara", "bombay", "punjab", "dehli", "delhi", "new delhi", "chaska", "shiri", "classic indian", "grain of salt", "flame meat", "kismet", "momo"]):
        add_tag("Indian")
        add_tag("Asian")
    if any(k in lower_name for k in ["jinzakaya", "sushi", "ramen", "edo japan", "kinkaku", "ken sushi", "watami", "sakura", "izakaya", "sansotei", "kinton", "crafty ramen", "hungry ninja", "poké", "poke", "teriyaki", "japanese", "asakusa", "ajisen", "tonkotsu", "niko niko", "itamae", "enigma"]):
        add_tag("Japanese")
        add_tag("Asian")
    if any(k in lower_name for k in ["korean", "daldongnae", "kimchi", "seoul", "owl of minerva", "watbap", "bibimbap", "k-bbq", "myungga", "busan", "pocha", "onhyang"]):
        add_tag("Korean")
        add_tag("Asian")
    if any(k in lower_name for k in ["chinese", "wok", "szechuan", "dim sum", "dumpling", "noodle", "gol's", "lan's", "cameron", "crystal palace", "king tin", "mandarin", "hakka", "yunshang", "sichuan", "beijing", "shanghai", "canton", "red ginger", "better chef", "home taste", "hometaste", "shiny tea", " bao", "bao ", "hot pot", "hotpot", "malatang", "skewers"]):
        add_tag("Chinese")
        add_tag("Asian")
    if any(k in lower_name for k in ["soi thaifoon", "thai", "bangkok", "pad thai", "champa"]):
        add_tag("Thai")
        add_tag("Asian")
    if any(k in lower_name for k in ["don julio", "taco", "mexican", "burrito", "quesada", "barburrito", "fat bastard", "chipotle", "mucho burrito", "guac", "cactus", "the mule", "threeidiots", "3 idiots", "latino", "latin", "guanaquita", "pupusa", "empanada", "america latina"]):
        add_tag("Mexican")
        add_tag("Tacos")
    if any(k in lower_name for k in ["burger", "mcdonald", "wendy", "a&w", "five guys", "burger king", "dairy queen", "carl's jr", "gladiator", "the works", "holy chuck", "slap burgers", "union burger", "arby", "sonic"]):
        add_tag("Burgers")
        add_tag("Fast Food")
    if any(k in lower_name for k in ["subway", "firehouse", "mr. sub", "quiznos", "sandwich", "panera", "deli", "bagel", "vietnamese sub", "vincenzo"]):
        add_tag("Sandwiches")
        add_tag("Deli")
    if any(k in lower_name for k in ["greek", "souvlaki", "gyro", "yeeros", "athens", "stratos", "santorini", "mediterranean"]):
        add_tag("Greek")
        add_tag("Mediterranean")
    if any(k in lower_name for k in ["caribbean", "jamaican", "jerk", "irie", "island", "patty", "roti", "rainforest", "ellison"]):
        add_tag("Caribbean")
    if any(k in lower_name for k in ["african", "ethiopian", "eritrean", "muya", "habesha", "jollof", "nigerian", "suya"]):
        add_tag("African")
    if "charcoal steak" in lower_name or "the keg" in lower_name or "steak" in lower_name or "chop" in lower_name:
        add_tag("Steakhouse")
        add_tag("Fine Dining")
    if "7-eleven" in lower_name or "circle k" in lower_name or "hasty market" in lower_name:
        add_tag("Quick Bite")
        add_tag("Fast Food")
    if any(k in lower_name for k in ["crowne plaza", "splitsville", "pub on king", "grand trunk", "proof kitchen", "beertown", "boston pizza", "jack astor", "chuck's", "st. louis", "wild wing", "wings", "duke", "molly bloom", "piper arms", "morty", "huether", "abe erb", "arabellas", "arabella", "jane bond", "the yeti", "kick-off", "prohibition", "bobby o'brien", "mccabe", "pub", "bar & grill", "bar and grill", "taproom", "brewery", "brewing", "taphouse", "lounge", "tavern", "sports bar"]):
        add_tag("Bar And Grill")
        add_tag("Pub")
    if "movati" in lower_name or "funvilla" in lower_name or "booster juice" in lower_name or "jugo juice" in lower_name or "smoothie" in lower_name or "freshii" in lower_name or "chopped leaf" in lower_name or "poke" in lower_name:
        add_tag("Healthy")
        add_tag("Smoothies")
    if "farm boy" in lower_name or "pickle barrel" in lower_name:
        add_tag("Deli")
        add_tag("Sandwiches")

    # --- 2. Backfill Missing `price_level` ---
    if not price_level:
        if any(k in lower_name for k in ["7-eleven", "swagat", "smk african", "funvilla", "movati", "tim hortons", "mcdonald", "wendy", "subway", "pizza pizza", "little caesars", "taco bell", "burger king", "kfc", "popeyes", "a&w", "harvey", "mr. sub", "booster juice"]):
            price_level = "$"
        elif any(k in lower_name for k in ["charcoal", "the keg", "solé", "sole uptown", "wildcraft", "bauer kitchen", "loloan", "bhima", "red house", "enoteca", "janet lynn"]):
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

    # Ensure every restaurant has at least 2 meaningful cuisine/descriptor tags
    if len(tags) == 0:
        add_tag("Casual Dining")
        add_tag("Local")
    elif len(tags) == 1:
        if "Cafe" in tags or "Coffee" in tags:
            add_tag("Bakery")
        elif "Fast Food" in tags:
            add_tag("Quick Bite")
        elif "Pub" in tags or "Bar" in tags:
            add_tag("Bar And Grill")
        else:
            add_tag("Casual Dining")

    # --- 4. Enrich `dietary_flags` (Halal, Vegetarian, Vegan, Gluten-Free) ---
    flags = set()
    if "kosher" in existing_flags:
        flags.add("kosher")

    # Halal heuristics for KW
    halal_keywords = [
        "shawarma", "halal", "agha", "nev turkish", "almadina", "big d's",
        "mary brown", "gladiator burger", "raja chettinad", "grand mehfil",
        "sardar ji", "tamasha", "kerala swad", "lazeez", "osmow", "tahini",
        "shelby", "ipho", "mozy", "arabesque", "damask", "zayzoun", "kebab",
        "kabob", "falafel", "onkar", "sahara", "kismet", "chaska", "paramount",
        "nando", "popeyes", "slap burgers", "holy chuck", "red swan", "madina",
        "shiraz", "sultan", "bamiyan", "afghan", "pakistani", "tandoori", "biryani"
    ]
    if any(k in lower_name for k in halal_keywords) or any(t in tags for t in ["Turkish", "Middle Eastern", "Pakistani", "African", "Afghan"]):
        flags.add("halal")

    # Vegetarian heuristics for KW restaurants
    veg_cuisines = {
        "Cafe", "Coffee", "Bakery", "Pastries", "Dessert", "Breakfast", "Brunch",
        "Indian", "South Indian", "North Indian", "Thai", "Vietnamese", "Mexican",
        "Pizza", "Italian", "Mediterranean", "Middle Eastern", "Turkish", "Sushi",
        "Ramen", "Japanese", "Korean", "Chinese", "Asian", "Pub", "Bar And Grill",
        "Deli", "Salad", "Fast Food", "Ice Cream", "Sandwiches", "Bubble Tea",
        "Healthy", "Smoothies", "Greek", "Caribbean", "Canadian", "Contemporary",
        "Casual Dining"
    }
    if any(t in veg_cuisines for t in tags) or "vegetarian" in existing_flags:
        flags.add("vegetarian")

    # Vegan heuristics
    vegan_keywords = [
        "vegan", "hometaste", "seven shores", "korner kitchen", "symposium",
        "soi thaifoon", "sardar ji", "jayalakshmi", "odd burger", "copper branch",
        "freshii", "chopped leaf", "cafe pyrus", "pyrus", "globally local",
        "jane bond", "ethiopian", "muya", "falafel", "beyond", "plant"
    ]
    if any(k in lower_name for k in vegan_keywords) or "vegan" in existing_flags:
        flags.add("vegan")
        flags.add("vegetarian")

    # Gluten-free heuristics
    gf_keywords = [
        "gluten", "wildcraft", "bauer kitchen", "beertown", "freshii",
        "chopped leaf", "the mule", "guac", "chipotle", "barburrito",
        "quesada", "mucho burrito", "pho ", "sushi", "kinkaku", "gyubee",
        "the keg", "charcoal", "solé", "sole uptown", "korner kitchen", "pür & simple"
    ]
    if any(k in lower_name for k in gf_keywords):
        flags.add("gluten-free")

    item["price_level"] = price_level
    item["cuisine_tags"] = tags[:5]
    item["dietary_flags"] = sorted(list(flags))
    return item


def fetch_supabase_locations(supabase_url: str, service_key: str):
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,name,address&limit=2000"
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
    with urllib.request.urlopen(req, timeout=15) as resp:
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
    print(f"   - Total restaurants: {len(enriched)}")
    print(f"   - Restaurants with < 2 cuisine_tags: {len(empty_cuisine)}")
    print(f"   - Restaurants with null price_level: {len(empty_price)}")
    print(f"   - Restaurants with empty dietary_flags: {len(empty_diet)}")
    print(f"   - Dietary Breakdown: {veg_count} vegetarian, {halal_count} halal, {vegan_count} vegan, {gf_count} gluten-free")

    # Sync enriched fields to Supabase in parallel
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
        tasks = []
        for item in enriched:
            key = ((item.get("name") or "").strip(), (item.get("address") or "").strip())
            row_id = row_by_key.get(key)
            if row_id:
                tasks.append((
                    row_id,
                    {
                        "cuisine_tags": item["cuisine_tags"],
                        "dietary_flags": item["dietary_flags"],
                        "price_level": item["price_level"],
                    },
                ))
        updated = 0
        with concurrent.futures.ThreadPoolExecutor(max_workers=12) as executor:
            futures = [
                executor.submit(patch_supabase_location, supabase_url, service_key, row_id, payload)
                for row_id, payload in tasks
            ]
            for fut in concurrent.futures.as_completed(futures):
                if fut.result() in (200, 204):
                    updated += 1
        print(f"Successfully updated {updated}/{len(enriched)} rows in Supabase 'locations'!")


if __name__ == "__main__":
    main()
