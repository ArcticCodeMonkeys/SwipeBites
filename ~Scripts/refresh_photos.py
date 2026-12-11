# AI-generated: written with Claude Code (Anthropic) and reviewed by Savit.
# See the GenAI section of the README.
"""
Replaces broken photo URLs in the Supabase 'locations' table with fresh ones from Google Places.

Stored lh3.googleusercontent.com photo links stop working after a while (they return 403).
For each row whose photo_url or any entry in photo_urls no longer loads (or whose photo_url
is missing from photo_urls), this keeps working URLs, finds the restaurant again with a Places
Text Search on its name and address when replacements are needed, resolves fresh public URLs,
checks that they load, and saves both photo_url and photo_urls (always including photo_url).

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

DEFAULT_GALLERY_SIZE = 4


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


def dedupe(urls) -> list[str]:
    seen = set()
    out = []
    for u in urls:
        if isinstance(u, str) and u and u not in seen:
            seen.add(u)
            out.append(u)
    return out


def url_loads(url: str) -> bool:
    """True if the URL returns an image."""
    try:
        with urllib.request.urlopen(urllib.request.Request(url), timeout=15) as resp:
            return resp.status == 200 and resp.headers.get_content_type().startswith("image/")
    except Exception:
        return False


def fetch_locations(supabase_url: str, service_key: str):
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,name,address,photo_url,photo_urls"
    headers = {"apikey": service_key, "Authorization": f"Bearer {service_key}"}
    with urllib.request.urlopen(urllib.request.Request(endpoint, headers=headers)) as resp:
        return json.loads(resp.read().decode("utf-8"))


def find_place(api_key: str, name: str, address: str):
    """Top Text Search result for the restaurant: (display name, address, photo names)."""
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
        [p["name"] for p in photos if p.get("name")],
    )


def resolve_photo_url(api_key: str, photo_name: str, max_width: int = 800):
    params = urllib.parse.urlencode({"maxWidthPx": max_width, "skipHttpRedirect": "true", "key": api_key})
    url = f"https://places.googleapis.com/v1/{photo_name}/media?{params}"
    with urllib.request.urlopen(urllib.request.Request(url), timeout=12) as resp:
        return json.loads(resp.read().decode("utf-8")).get("photoUri")


def update_photos(supabase_url: str, service_key: str, row_id: str, photo_url: str, photo_urls: list[str]):
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?id=eq.{row_id}"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "application/json",
        "Prefer": "return=minimal",
    }
    body = json.dumps({"photo_url": photo_url, "photo_urls": photo_urls}).encode("utf-8")
    req = urllib.request.Request(endpoint, data=body, headers=headers, method="PATCH")
    with urllib.request.urlopen(req) as resp:
        return resp.status


def resolve_working_photos(api_key: str, photo_names: list[str], existing: set[str], count: int):
    """Resolve up to `count` new working photo URLs not already in `existing`."""
    resolved = []
    seen = set(existing)
    last_http_error = None
    for photo_name in photo_names:
        if len(resolved) >= count:
            break
        try:
            url = resolve_photo_url(api_key, photo_name)
        except urllib.error.HTTPError as e:
            last_http_error = e.code
            continue
        except Exception:
            continue
        if url and url not in seen and url_loads(url):
            seen.add(url)
            resolved.append(url)
    return resolved, last_http_error


def refresh(api_key: str, loc: dict, url_ok: dict[str, bool]):
    """New working (photo_url, photo_urls, note) for a location, or (None, None, reason)."""
    main_url = loc.get("photo_url") or None
    raw_gallery = loc.get("photo_urls") or []
    unique_gallery = dedupe(raw_gallery)

    main_ok = bool(main_url) and url_ok.get(main_url, False)
    working_gallery = [u for u in unique_gallery if url_ok.get(u, False)]
    has_broken_gallery = any(not isinstance(u, str) or not u or not url_ok.get(u, False) for u in raw_gallery)

    if main_ok:
        kept = dedupe([main_url] + working_gallery)
        target_count = max(len(unique_gallery), 1)
        needed = max(0, target_count - len(kept))
        if needed == 0:
            reason = (
                "removed broken gallery URLs and kept main photo_url"
                if has_broken_gallery
                else "added main photo_url to photo_urls"
            )
            return main_url, kept, f"{reason} ({len(kept)} total)"

        try:
            found = find_place(api_key, loc["name"], loc.get("address") or "")
        except urllib.error.HTTPError as e:
            return None, None, f"search failed ({e.code})"
        except Exception as e:
            return None, None, f"search failed ({e})"
        if not found:
            return None, None, "no search result"
        found_name, found_address, photo_names = found

        # Skip photo_names[0] because main_url already loads and typically came from it.
        fresh, last_http_error = resolve_working_photos(api_key, photo_names[1:], set(kept), needed)
        if not fresh and last_http_error is not None:
            return None, None, f"photo lookup failed ({last_http_error})"
        new_urls = dedupe(kept + fresh)
        return (
            main_url,
            new_urls,
            f"matched '{found_name}' at {found_address} ({len(fresh)} new, {len(new_urls)} total)",
        )

    # Main photo_url is missing or broken.
    target_count = len(unique_gallery) or DEFAULT_GALLERY_SIZE
    try:
        found = find_place(api_key, loc["name"], loc.get("address") or "")
    except urllib.error.HTTPError as e:
        return None, None, f"search failed ({e.code})"
    except Exception as e:
        return None, None, f"search failed ({e})"
    if not found:
        return None, None, "no search result"
    found_name, found_address, photo_names = found
    if not photo_names:
        if working_gallery:
            return (
                working_gallery[0],
                working_gallery,
                f"'{found_name}' has no photos; promoted working gallery photo ({len(working_gallery)} total)",
            )
        return None, None, f"'{found_name}' has no photos"

    needed = max(1, target_count - len(working_gallery))
    fresh, last_http_error = resolve_working_photos(api_key, photo_names, set(working_gallery), needed)
    if not fresh:
        if working_gallery:
            return (
                working_gallery[0],
                working_gallery,
                f"'{found_name}' had no working Google photos; promoted working gallery photo ({len(working_gallery)} total)",
            )
        if last_http_error is not None:
            return None, None, f"photo lookup failed ({last_http_error})"
        return None, None, "new photo URLs don't load"

    new_main = fresh[0]
    new_urls = dedupe([new_main] + working_gallery + fresh[1:])
    return (
        new_main,
        new_urls,
        f"matched '{found_name}' at {found_address} ({len(fresh)} new, {len(new_urls)} total)",
    )


def get_plan_path() -> str:
    return os.path.join(os.path.dirname(__file__), "refresh_photos_plan.json")


def plan(google_key: str, supabase_url: str, service_key: str):
    """Find replacements for broken photos and save them to the plan file."""
    locations = fetch_locations(supabase_url, service_key)
    all_urls = dedupe(
        u
        for loc in locations
        for u in ([loc.get("photo_url")] + (loc.get("photo_urls") or []))
    )
    print(f"Checking {len(all_urls)} unique photo URLs across {len(locations)} locations...")
    with concurrent.futures.ThreadPoolExecutor(max_workers=24) as pool:
        url_ok = dict(zip(all_urls, pool.map(url_loads, all_urls)))

    to_update = []
    broken_main_count = 0
    broken_gallery_count = 0
    missing_main_count = 0
    for loc in locations:
        main_url = loc.get("photo_url") or None
        raw_gallery = loc.get("photo_urls") or []
        unique_gallery = dedupe(raw_gallery)

        main_ok = bool(main_url) and url_ok.get(main_url, False)
        has_broken_gallery = any(not isinstance(u, str) or not u or not url_ok.get(u, False) for u in raw_gallery)
        main_missing_from_gallery = main_ok and main_url not in unique_gallery

        if not main_ok:
            broken_main_count += 1
        if has_broken_gallery:
            broken_gallery_count += 1
        if main_missing_from_gallery:
            missing_main_count += 1
        if not main_ok or has_broken_gallery or main_missing_from_gallery:
            to_update.append(loc)

    print(
        f"{len(to_update)} locations need updates "
        f"({broken_main_count} broken photo_url, "
        f"{broken_gallery_count} with broken photo_urls, "
        f"{missing_main_count} missing photo_url in photo_urls).\n"
    )

    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        results = list(pool.map(lambda loc: refresh(google_key, loc, url_ok), to_update))

    updates = []
    for loc, (new_url, new_urls, note) in zip(to_update, results):
        status = "OK  " if new_url else "SKIP"
        print(f"{status} {loc['name']} ({loc.get('address')}): {note}")
        if new_url:
            updates.append({
                "id": loc["id"],
                "name": loc["name"],
                "photo_url": new_url,
                "photo_urls": new_urls,
                "note": note,
            })

    with open(get_plan_path(), "w", encoding="utf-8") as f:
        json.dump(updates, f, indent=2)
    print(f"\nWould update {len(updates)} of {len(to_update)} locations.")
    print(f"Dry run: nothing was written to Supabase. Plan saved to {get_plan_path()}.")
    print("Re-run with --apply to save it.")


def apply_plan(supabase_url: str, service_key: str):
    """Write the saved plan to Supabase, with no further Google calls."""
    with open(get_plan_path(), "r", encoding="utf-8") as f:
        updates = json.load(f)
    for update in updates:
        photo_url = update["photo_url"]
        photo_urls = dedupe([photo_url] + (update.get("photo_urls") or []))
        update_photos(supabase_url, service_key, update["id"], photo_url, photo_urls)
        print(f"Updated {update['name']} ({len(photo_urls)} photos)")
    print(f"\nUpdated {len(updates)} locations.")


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
