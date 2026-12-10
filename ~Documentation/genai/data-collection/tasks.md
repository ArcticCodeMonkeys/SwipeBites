# Restaurant data collection: tasks

*Reconstructed in December 2026 from commits `a825eed`, `1f61f0a`, `d3aff97`, `0572a4c` and `7ea313a`.*

**Initial collection and seeding (`a825eed`, 2026-10-16)**
- [x] Add Google Places and Supabase keys to `.env.example`.
- [x] `collect_data.py`: fetch KW restaurants from Google Places API (New) with field masking, query OpenStreetMap Overpass for dietary tags, match by proximity and name, and save `kw_restaurants.json`.
- [x] `seed_supabase.py`: bulk-insert `kw_restaurants.json` into Supabase `public.locations` via PostgREST using the `service_role` key.

**Enrichment and photo CDN resolution (`1f61f0a`, 2026-10-29)**
- [x] `enrich_restaurants.py`: add KW name/keyword cuisine rules, dietary heuristics (halal, vegetarian, vegan, gluten-free), price-level backfill, and concurrent Supabase `PATCH` sync.
- [x] `resolve_photos.py`: fix the `~Scripts/kw_restaurants.json` path, sync already-resolved `lh3.googleusercontent.com` URLs from Supabase before calling Google Places, and update both Supabase and local JSON.
- [x] Clean up `collect_data.py` to align with the `~Scripts/` layout.

**Catalog expansion and Sprint 3 tags (`d3aff97`, 2026-11-05)**
- [x] Expand `collect_data.py` to 29 Kitchener-Waterloo hubs, three place-type batches per hub, 12 supplemental `searchText` queries, incremental deduplication, and parallel photo URL resolution.
- [x] Add `Budget`, `Expensive` and `Late Night` descriptor tags and minimum two-tag fallback rules in `enrich_restaurants.py`, and call `enrich_restaurant` directly from `collect_data.py`.
- [x] Update `seed_supabase.py` to deduplicate against existing Supabase `(name, address)` rows and insert in batches of 100.

**Data quality filters (`0572a4c`, 2026-11-12; `7ea313a`, 2026-11-20)**
- [x] Automatically filter out restaurants without a resolved `photo_url` in `collect_data.py` (`0572a4c`).
- [x] Require valid `hours_of_operation` in both `collect_data.py` and `seed_supabase.py` so closed/unknown-hours entries are excluded (`7ea313a`).
