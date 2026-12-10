# Restaurant data collection: plan

*Reconstructed in December 2026 from commits `a825eed`, `1f61f0a`, `d3aff97`, `0572a4c` and `7ea313a`, and `~Documentation/planning/deliverables/Sprint2_Josh_Deliverables.md`.*

Split the pipeline into four standalone Python scripts under `~Scripts/` that read credentials from `.env` and share `~Scripts/kw_restaurants.json` as the local working dataset:

1. **Collection and OSM merge (`~Scripts/collect_data.py`):**
   - Query `places.googleapis.com/v1/places:searchNearby` across 29 Kitchener-Waterloo hubs with three place-type batches per hub to work around the 20-result-per-request limit, plus 12 supplemental `searchText` queries to reach 450+ unique places.
   - Query the OpenStreetMap Overpass API (with three mirror fallbacks) over the KW bounding box for `diet:*` and dietary cuisine tags, then match OSM entries to Google Places records within 100 m using Haversine distance and token/substring name similarity.
   - Resolve photo media references concurrently (`ThreadPoolExecutor`) into `lh3.googleusercontent.com` URLs, reusing any CDN URLs already saved in `kw_restaurants.json`.
   - Filter out non-food Google types, drop any place without a resolved photo URL or valid `hours_of_operation`, run `enrich_restaurant`, and save the merged catalog to `~Scripts/kw_restaurants.json`.

2. **Enrichment and normalization (`~Scripts/enrich_restaurants.py`):**
   - Expose `enrich_restaurant(item)` (imported by `collect_data.py` and runnable standalone over `kw_restaurants.json`) to fill sparse `cuisine_tags`, backfill missing `price_level`, derive `Budget` / `Expensive` / `Late Night` tags, ensure every entry has at least two tags, and apply KW-specific dietary heuristics.
   - Sync updated `cuisine_tags`, `dietary_flags` and `price_level` to existing Supabase `locations` rows in parallel via REST `PATCH`.

3. **Photo CDN resolution (`~Scripts/resolve_photos.py`):**
   - Fetch existing `locations` rows from Supabase, sync already-resolved `lh3.googleusercontent.com` URLs into `~Scripts/kw_restaurants.json` at zero API cost, and resolve any remaining `places.googleapis.com` media references using `skipHttpRedirect=true` in both Supabase and the local JSON.

4. **Database seeding (`~Scripts/seed_supabase.py`):**
   - Load `~Scripts/kw_restaurants.json`, skip entries missing valid `hours_of_operation`, fetch existing `(name, address)` pairs from Supabase, and `POST` only new rows in batches of 100 using the `service_role` key.

**Ownership:** Josh selected the APIs, designed the `locations` schema and KW dietary/cuisine rules (`Sprint2_Josh_Deliverables.md`), and ran and verified the scripts against Google Places, Overpass and Supabase; Gemini (Gemini CLI / Antigravity in IntelliJ) wrote and iterated on the Python scripts.
