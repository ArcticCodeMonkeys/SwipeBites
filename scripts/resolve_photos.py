"""
Resolves Google Places API photo references in the Supabase 'locations' table
to public lh3.googleusercontent.com URLs.

Run this once to patch existing rows. Future runs of collect_data.py will
resolve photos at collection time.

Requires .env with:
  - google-places-api-key
  - supabase-url
  - supabase-service-role-key
"""

import json
import os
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
                        env[k.strip()] = v.strip().strip('"\'')
            break
    return env


def resolve_photo_url(api_key: str, api_photo_url: str, max_width: int = 800) -> str | None:
    """
    Takes a stored API photo URL like:
      https://places.googleapis.com/v1/places/PLACE_ID/photos/PHOTO_REF/media
    Calls it with skipHttpRedirect=true to get the public CDN URL back as JSON.
    """
    url = f"{api_photo_url}?maxWidthPx={max_width}&skipHttpRedirect=true&key={api_key}"
    req = urllib.request.Request(url)
    try:
        with urllib.request.urlopen(req) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            return data.get("photoUri")
    except Exception as e:
        print(f"   [!] Failed to resolve {api_photo_url}: {e}")
        return None


def fetch_locations(supabase_url: str, service_key: str):
    """Fetch all rows from the locations table."""
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,photo_url"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
    }
    req = urllib.request.Request(endpoint, headers=headers)
    with urllib.request.urlopen(req) as resp:
        return json.loads(resp.read().decode("utf-8"))


def update_photo_url(supabase_url: str, service_key: str, row_id: str, new_url: str):
    """PATCH a single row's photo_url."""
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?id=eq.{row_id}"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "application/json",
        "Prefer": "return=minimal"
    }
    body = json.dumps({"photo_url": new_url}).encode("utf-8")
    req = urllib.request.Request(endpoint, data=body, headers=headers, method="PATCH")
    with urllib.request.urlopen(req) as resp:
        return resp.status


def main():
    env = load_env_vars()

    google_key = os.getenv("GOOGLE_PLACES_API_KEY") or env.get("google-places-api-key")
    supabase_url = os.getenv("SUPABASE_URL") or env.get("supabase-url")
    service_key = (
        os.getenv("SUPABASE_SERVICE_ROLE_KEY")
        or env.get("supabase-service-role-key")
        or env.get("supabase-key")
    )

    if not google_key:
        print("[!] Missing google-places-api-key in .env")
        return
    if not supabase_url or not service_key:
        print("[!] Missing supabase-url or supabase-service-role-key in .env")
        return

    print("Fetching locations from Supabase...")
    locations = fetch_locations(supabase_url, service_key)
    print(f"Found {len(locations)} locations.\n")

    needs_resolving = [
        loc for loc in locations
        if loc.get("photo_url")
        and "places.googleapis.com" in loc["photo_url"]
    ]
    already_resolved = [
        loc for loc in locations
        if loc.get("photo_url")
        and "lh3.googleusercontent.com" in loc["photo_url"]
    ]
    no_photo = [loc for loc in locations if not loc.get("photo_url")]

    print(f"   {len(already_resolved)} already have public CDN URLs (skipping)")
    print(f"   {len(no_photo)} have no photo URL at all (skipping)")
    print(f"   {len(needs_resolving)} need API reference -> CDN resolution\n")

    if not needs_resolving:
        print("Nothing to do!")
        return

    resolved = 0
    failed = 0

    for loc in needs_resolving:
        row_id = loc["id"]
        api_url = loc["photo_url"]

        public_url = resolve_photo_url(google_key, api_url)
        if public_url:
            update_photo_url(supabase_url, service_key, row_id, public_url)
            resolved += 1
            print(f"   [{resolved}/{len(needs_resolving)}] Resolved: {row_id[:8]}...")
        else:
            failed += 1

    print(f"\nDone! Resolved {resolved} photo URLs, {failed} failed.")


if __name__ == "__main__":
    main()
