# AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
# See the GenAI section of the README.
"""
Replaces broken photo URLs in the Supabase 'locations' table with fresh ones from Google Places.

Stored lh3.googleusercontent.com photo links stop working after a while (they return 403).
For each row whose photo_url no longer loads, this finds the restaurant again with a Places
Text Search on its name and address, resolves its first photo to a new public URL, checks
that URL loads, and saves it.

Dry run by default: prints what it would change and saves it to refresh_photos_plan.json.
Pass --apply to write that saved plan to Supabase without calling Google again.

  python3 refresh_photos.py           # dry run, saves the plan
  python3 refresh_photos.py --apply   # update Supabase from the plan

Requires .env with:
  - google-places-api-key
  - supabase-url
  - supabase-service-role-key
"""

import concurrent.futures
import json
import os
import sys
import urllib.error
import urllib.parse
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


def url_loads(url: str) -> bool:
    """True if the URL returns an image."""
    try:
        with urllib.request.urlopen(urllib.request.Request(url), timeout=15) as resp:
            return resp.status == 200 and resp.headers.get_content_type().startswith("image/")
    except Exception:
        return False


def fetch_locations(supabase_url: str, service_key: str):
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,name,address,photo_url"
    headers = {"apikey": service_key, "Authorization": f"Bearer {service_key}"}
    with urllib.request.urlopen(urllib.request.Request(endpoint, headers=headers)) as resp:
        return json.loads(resp.read().decode("utf-8"))


def find_place(api_key: str, name: str, address: str):
    """Top Text Search result for the restaurant: (display name, address, first photo name)."""
    headers = {
        "Content-Type": "application/json",
        "X-Goog-Api-Key": api_key,
        "X-Goog-FieldMask": "places.displayName,places.formattedAddress,places.photos",
    }
    payload = {"textQuery": f"{name}, {address}", "pageSize": 1}
    req = urllib.request.Request(
        "https://places.googleapis.com/v1/places:searchText",
        data=json.dumps(payload).encode("utf-8"),
        headers=headers,
    )
    with urllib.request.urlopen(req, timeout=15) as resp:
        places = json.loads(resp.read().decode("utf-8")).get("places", [])
    if not places:
        return None
    place = places[0]
    photos = place.get("photos") or []
    return (
        place.get("displayName", {}).get("text", ""),
        place.get("formattedAddress", ""),
        photos[0]["name"] if photos else None,
    )


def resolve_photo_url(api_key: str, photo_name: str, max_width: int = 800):
    params = urllib.parse.urlencode({"maxWidthPx": max_width, "skipHttpRedirect": "true", "key": api_key})
    url = f"https://places.googleapis.com/v1/{photo_name}/media?{params}"
    with urllib.request.urlopen(urllib.request.Request(url), timeout=12) as resp:
        return json.loads(resp.read().decode("utf-8")).get("photoUri")


def update_photo_url(supabase_url: str, service_key: str, row_id: str, new_url: str):
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?id=eq.{row_id}"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "application/json",
        "Prefer": "return=minimal",
    }
    body = json.dumps({"photo_url": new_url}).encode("utf-8")
    req = urllib.request.Request(endpoint, data=body, headers=headers, method="PATCH")
    with urllib.request.urlopen(req) as resp:
        return resp.status


def refresh(api_key: str, loc: dict):
    """New working photo URL for a location, or (None, reason)."""
    try:
        found = find_place(api_key, loc["name"], loc.get("address") or "")
    except urllib.error.HTTPError as e:
        return None, f"search failed ({e.code})"
    if not found:
        return None, "no search result"
    found_name, found_address, photo_name = found
    if not photo_name:
        return None, f"'{found_name}' has no photos"
    try:
        new_url = resolve_photo_url(api_key, photo_name)
    except urllib.error.HTTPError as e:
        return None, f"photo lookup failed ({e.code})"
    if not new_url or not url_loads(new_url):
        return None, "new photo URL doesn't load"
    return new_url, f"matched '{found_name}' at {found_address}"


def get_plan_path() -> str:
    return os.path.join(os.path.dirname(__file__), "refresh_photos_plan.json")


def plan(google_key: str, supabase_url: str, service_key: str):
    """Find replacements for every broken photo and save them to the plan file."""
    locations = fetch_locations(supabase_url, service_key)
    print(f"Checking {len(locations)} photo URLs...")
    with concurrent.futures.ThreadPoolExecutor(max_workers=24) as pool:
        loads = list(pool.map(lambda loc: bool(loc.get("photo_url")) and url_loads(loc["photo_url"]), locations))
    broken = [loc for loc, ok in zip(locations, loads) if not ok]
    print(f"{len(broken)} don't load.\n")

    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        results = list(pool.map(lambda loc: refresh(google_key, loc), broken))

    updates = []
    for loc, (new_url, note) in zip(broken, results):
        status = "OK  " if new_url else "SKIP"
        print(f"{status} {loc['name']} ({loc.get('address')}): {note}")
        if new_url:
            updates.append({"id": loc["id"], "name": loc["name"], "photo_url": new_url, "note": note})

    with open(get_plan_path(), "w", encoding="utf-8") as f:
        json.dump(updates, f, indent=2)
    print(f"\nWould update {len(updates)} of {len(broken)} broken photos.")
    print(f"Dry run: nothing was written to Supabase. Plan saved to {get_plan_path()}.")
    print("Re-run with --apply to save it.")


def apply_plan(supabase_url: str, service_key: str):
    """Write the saved plan to Supabase, with no further Google calls."""
    with open(get_plan_path(), "r", encoding="utf-8") as f:
        updates = json.load(f)
    for update in updates:
        update_photo_url(supabase_url, service_key, update["id"], update["photo_url"])
        print(f"Updated {update['name']}")
    print(f"\nUpdated {len(updates)} photos.")


def main():
    env = load_env_vars()
    google_key = os.getenv("GOOGLE_PLACES_API_KEY") or env.get("google-places-api-key")
    supabase_url = os.getenv("SUPABASE_URL") or env.get("supabase-url")
    service_key = os.getenv("SUPABASE_SERVICE_ROLE_KEY") or env.get("supabase-service-role-key")
    if not (supabase_url and service_key):
        sys.exit("Missing supabase-url or supabase-service-role-key in .env")

    if "--apply" in sys.argv:
        if not os.path.isfile(get_plan_path()):
            sys.exit("No plan found. Run without --apply first.")
        apply_plan(supabase_url, service_key)
    else:
        if not google_key:
            sys.exit("Missing google-places-api-key in .env")
        plan(google_key, supabase_url, service_key)


if __name__ == "__main__":
    main()
