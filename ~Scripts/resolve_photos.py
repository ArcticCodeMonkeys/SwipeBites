# AI-generated: written with Gemini (Gemini CLI / Antigravity) and reviewed by Josh.
# The requirements and plan are in ~Documentation/genai/data-collection/.
"""
Resolves Google Places API photo references in the Supabase 'locations' table
and local '~Scripts/kw_restaurants.json' to public lh3.googleusercontent.com URLs.

1. First syncs any already-resolved CDN URLs from Supabase 'locations' into
   '~Scripts/kw_restaurants.json' by matching on (name, address) — zero Google API cost.
2. Resolves any remaining 'places.googleapis.com' photo URLs via the Google Places
   media endpoint and updates both Supabase and '~Scripts/kw_restaurants.json'.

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
                        env[k.strip()] = v.strip().strip("\"'")
            break
    return env


def get_json_path() -> str:
    return os.path.join(os.path.dirname(__file__), "kw_restaurants.json")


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
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,name,address,photo_url"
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
        or env.get("supabase-publishable-key")
    )

    json_path = get_json_path()
    local_restaurants = []
    if os.path.isfile(json_path):
        with open(json_path, "r", encoding="utf-8") as f:
            local_restaurants = json.load(f)
        print(f"Loaded {len(local_restaurants)} local restaurants from {json_path}")

    locations = []
    if supabase_url and service_key:
        print("Fetching locations from Supabase...")
        try:
            locations = fetch_locations(supabase_url, service_key)
            print(f"Found {len(locations)} locations in Supabase.\n")
        except Exception as e:
            print(f"[!] Could not fetch from Supabase ({e}), continuing with local JSON only.\n")

    # Build lookup of already-resolved CDN URLs from Supabase by (name, address) and name
    cdn_by_key = {}
    cdn_by_name = {}
    for loc in locations:
        purl = loc.get("photo_url") or ""
        if "lh3.googleusercontent.com" in purl:
            key = ((loc.get("name") or "").strip(), (loc.get("address") or "").strip())
            cdn_by_key[key] = purl
            cdn_by_name[(loc.get("name") or "").strip()] = purl

    # Step 1: Resolve Supabase rows that still have places.googleapis.com URLs
    needs_resolving_db = [
        loc for loc in locations
        if loc.get("photo_url") and "places.googleapis.com" in loc["photo_url"]
    ]
    already_resolved_db = [
        loc for loc in locations
        if loc.get("photo_url") and "lh3.googleusercontent.com" in loc["photo_url"]
    ]
    print(f"Supabase status: {len(already_resolved_db)} CDN URLs, {len(needs_resolving_db)} needing resolution.")

    if needs_resolving_db and google_key:
        resolved_db = 0
        for loc in needs_resolving_db:
            row_id = loc["id"]
            api_url = loc["photo_url"]
            public_url = resolve_photo_url(google_key, api_url)
            if public_url:
                update_photo_url(supabase_url, service_key, row_id, public_url)
                resolved_db += 1
                key = ((loc.get("name") or "").strip(), (loc.get("address") or "").strip())
                cdn_by_key[key] = public_url
                cdn_by_name[(loc.get("name") or "").strip()] = public_url
                print(f"   [Supabase {resolved_db}/{len(needs_resolving_db)}] Resolved: {loc.get('name')}")

    # Step 2: Sync/resolve local ~Scripts/kw_restaurants.json
    if local_restaurants:
        synced_from_db = 0
        resolved_via_api = 0
        already_local_cdn = 0
        failed_local = 0

        for item in local_restaurants:
            purl = item.get("photo_url") or ""
            if "lh3.googleusercontent.com" in purl:
                already_local_cdn += 1
                continue

            key = ((item.get("name") or "").strip(), (item.get("address") or "").strip())
            name_only = (item.get("name") or "").strip()

            if key in cdn_by_key:
                item["photo_url"] = cdn_by_key[key]
                synced_from_db += 1
            elif name_only in cdn_by_name:
                item["photo_url"] = cdn_by_name[name_only]
                synced_from_db += 1
            elif "places.googleapis.com" in purl and google_key:
                public_url = resolve_photo_url(google_key, purl)
                if public_url:
                    item["photo_url"] = public_url
                    resolved_via_api += 1
                    print(f"   [Local API {resolved_via_api}] Resolved: {name_only}")
                else:
                    failed_local += 1
            else:
                failed_local += 1

        with open(json_path, "w", encoding="utf-8") as f:
            json.dump(local_restaurants, f, indent=2)

        print(
            f"\nLocal JSON ({json_path}) summary:\n"
            f"   - {already_local_cdn} already had CDN URLs\n"
            f"   - {synced_from_db} synced from Supabase CDN URLs\n"
            f"   - {resolved_via_api} newly resolved via Google Places API\n"
            f"   - {failed_local} unresolved/missing"
        )


if __name__ == "__main__":
    main()
