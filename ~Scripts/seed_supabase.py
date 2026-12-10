# AI-generated: written with Gemini (Gemini CLI / Antigravity) and reviewed by Josh.
# The requirements and plan are in ~Documentation/genai/data-collection/.
import json
import os
import urllib.error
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


def norm_key(name: str, address: str) -> tuple[str, str]:
    return ((name or "").strip().lower(), (address or "").strip().lower())


def has_valid_hours(hours) -> bool:
    return isinstance(hours, list) and any(isinstance(h, str) and h.strip() for h in hours)


def fetch_existing_locations(supabase_url: str, service_key: str) -> list[dict]:
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations?select=id,name,address&limit=2000"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
    }
    req = urllib.request.Request(endpoint, headers=headers)
    with urllib.request.urlopen(req, timeout=20) as resp:
        return json.loads(resp.read().decode("utf-8"))


def insert_batch(supabase_url: str, service_key: str, batch: list[dict]) -> int:
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "application/json",
        "Prefer": "return=minimal"
    }
    req = urllib.request.Request(
        endpoint,
        data=json.dumps(batch).encode("utf-8"),
        headers=headers,
        method="POST"
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        return resp.status


def main():
    env = load_env_vars()
    supabase_url = os.getenv("SUPABASE_URL") or env.get("supabase-url")
    service_key = (
        os.getenv("SUPABASE_SERVICE_ROLE_KEY")
        or env.get("supabase-service-role-key")
        or env.get("supabase-key")
        or env.get("supabase-publishable-key")
    )

    if not supabase_url or not service_key:
        print("[!] Error: Missing supabase-url or supabase-service-role-key in .env")
        return

    json_path = os.path.join(os.path.dirname(__file__), "kw_restaurants.json")
    if not os.path.isfile(json_path):
        print(f"[!] Error: {json_path} not found. Run collect_data.py first.")
        return

    with open(json_path, "r", encoding="utf-8") as f:
        restaurants = json.load(f)

    valid_restaurants = [r for r in restaurants if has_valid_hours(r.get("hours_of_operation"))]
    skipped_missing_hours = len(restaurants) - len(valid_restaurants)

    print(f"Loaded {len(restaurants)} restaurants from {json_path}")
    if skipped_missing_hours:
        print(f"[!] Skipping {skipped_missing_hours} restaurants missing hours_of_operation.")
    print(f"Connecting to Supabase at {supabase_url}...")

    try:
        existing_rows = fetch_existing_locations(supabase_url, service_key)
        existing_keys = {
            norm_key(r.get("name", ""), r.get("address", ""))
            for r in existing_rows
        }
        print(f"Found {len(existing_rows)} existing locations in Supabase.")
    except Exception as e:
        print(f"[!] Could not fetch existing locations ({e}), proceeding with insert...")
        existing_keys = set()

    new_restaurants = []
    seen_in_batch = set(existing_keys)
    for item in valid_restaurants:
        nk = norm_key(item.get("name", ""), item.get("address", ""))
        if nk not in seen_in_batch:
            new_restaurants.append(item)
            seen_in_batch.add(nk)

    if not new_restaurants:
        print("All valid restaurants in kw_restaurants.json are already present in Supabase 'locations'!")
        return

    print(f"Inserting {len(new_restaurants)} new unique restaurants in batches of 100...")
    batch_size = 100
    inserted_total = 0

    try:
        for i in range(0, len(new_restaurants), batch_size):
            batch = new_restaurants[i:i + batch_size]
            status = insert_batch(supabase_url, service_key, batch)
            if status in (200, 201):
                inserted_total += len(batch)
                print(f"   [Batch {i // batch_size + 1}] Inserted {len(batch)} rows ({inserted_total}/{len(new_restaurants)})")
            else:
                print(f"   [!] Batch {i // batch_size + 1} returned status {status}")

        final_rows = fetch_existing_locations(supabase_url, service_key)
        print(f"\n[SUCCESS] Inserted {inserted_total} new restaurants. Supabase 'locations' now holds {len(final_rows)} total restaurants!")
    except urllib.error.HTTPError as e:
        print(f"[!] HTTP Error {e.code}: {e.read().decode('utf-8')}")
    except Exception as e:
        print(f"[!] Error during bulk insert: {e}")


if __name__ == "__main__":
    main()
