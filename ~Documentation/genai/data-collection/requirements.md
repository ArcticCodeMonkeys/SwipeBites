# Restaurant data collection: requirements

*Reconstructed in December 2026 from commits `a825eed`, `1f61f0a`, `d3aff97`, `0572a4c` and `7ea313a`, and `~Documentation/planning/deliverables/Sprint2_Josh_Deliverables.md`.*

**Context (2026-10-16 to 2026-11-20):** SwipeBites needed a pre-cached catalog of Kitchener-Waterloo restaurants in Supabase (`public.locations`) so the server and recommendation engine wouldn't make live third-party API calls per session. Google Places data alone had sparse dietary tags, inconsistent cuisine categories, missing price levels, and photo references requiring an API key to load.

**Requirements:**
1. **Kitchener-Waterloo catalog:** collect 400–450 unique restaurants across Kitchener and Waterloo using the Google Places API (New) with field masking to stay within the free tier, supporting incremental re-runs without creating duplicates.
2. **Dietary coverage:** combine Google Places dietary fields with OpenStreetMap Overpass `diet:*` tags via geospatial proximity and name matching, supplemented by local KW heuristics, so the recommendation engine has reliable `dietary_flags` (`halal`, `vegetarian`, `vegan`, `gluten-free`, `kosher`).
3. **Clean cuisine and descriptor tags:** strip non-food Google place types, normalize cuisine names, backfill missing `price_level` values (`$`–`$$$`), add Sprint 3 descriptor tags (`Budget`, `Expensive`, `Late Night`), and guarantee at least two meaningful tags per restaurant.
4. **Public photo URLs:** resolve Google Places photo references to public `lh3.googleusercontent.com` CDN URLs so clients can display restaurant cards without exposing the Google API key, and reuse already-resolved CDN URLs from Supabase to avoid redundant API calls.
5. **Data quality filtering:** automatically exclude restaurants missing a valid photo URL or missing `hours_of_operation`, both during collection and before database seeding.
6. **Idempotent Supabase seeding:** bulk-insert new restaurants into `public.locations` using the `service_role` key in batches, deduplicating by normalized `(name, address)`, and support syncing enriched tags/flags/price levels back to existing rows.
7. **Zero extra Python dependencies:** use only the Python standard library so any teammate can run the scripts directly.
