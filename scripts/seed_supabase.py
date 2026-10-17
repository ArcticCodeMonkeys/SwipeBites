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

def main():
    env = load_env_vars()
    supabase_url = os.getenv("SUPABASE_URL") or env.get("supabase-url")
    service_key = os.getenv("SUPABASE_SERVICE_ROLE_KEY") or env.get("supabase-service-role-key") or env.get("supabase-key")

    if not supabase_url or not service_key:
        print("[!] Error: Missing supabase-url or supabase-service-role-key in .env")
        return

    json_path = os.path.join(os.path.dirname(__file__), "kw_restaurants.json")
    if not os.path.isfile(json_path):
        print(f"[!] Error: {json_path} not found. Run collect_data.py first.")
        return

    with open(json_path, "r", encoding="utf-8") as f:
        restaurants = json.load(f)

    print(f"Loaded {len(restaurants)} restaurants from {json_path}")
    print(f"Connecting to Supabase at {supabase_url}...")

    # PostgREST bulk insert endpoint
    endpoint = f"{supabase_url.rstrip('/')}/rest/v1/locations"
    headers = {
        "apikey": service_key,
        "Authorization": f"Bearer {service_key}",
        "Content-Type": "application/json",
        "Prefer": "return=minimal"
    }

    req = urllib.request.Request(
        endpoint,
        data=json.dumps(restaurants).encode("utf-8"),
        headers=headers,
        method="POST"
    )

    try:
        with urllib.request.urlopen(req) as resp:
            if resp.status in (200, 201):
                print(f"[SUCCESS] Successfully bulk inserted {len(restaurants)} restaurants into Supabase 'locations' table!")
            else:
                print(f"Server returned status {resp.status}")
    except urllib.error.HTTPError as e:
        print(f"[!] HTTP Error {e.code}: {e.read().decode('utf-8')}")
    except Exception as e:
        print(f"[!] Error during bulk insert: {e}")

if __name__ == "__main__":
    main()
