# Menu and menu-photo collection: plan

*Reconstructed in December 2026 from commits `6095531`, `7ea313a`, `cc3a43e` and `001ea18`.*

Build four layered Python scripts in `~Scripts/` that progressively increase menu and menu-photo coverage on `~Scripts/kw_restaurants.json` and sync changes to Supabase `public.locations`:

1. **Initial website & multi-photo collector (`~Scripts/collect_menus.py`):**
   - Batch-fetch `websiteUri` and multi-photo arrays from Google Places (`searchNearby` across KW hubs plus targeted `searchText` for misses) and resolve photo URLs with retry.
   - Scrape official websites for schema.org JSON-LD `MenuItem` objects and HTML dish-and-price blocks; set `menu_items` to `None` when a site has no scrapable text menu.
   - Patch `photo_urls`, `menu_url` and `menu_items` to Supabase.

2. **Apify Uber Eats menu scraper & matcher (`~Scripts/collect_apify_menus.py`):**
   - Query the Apify Uber Eats actor across four KW anchor addresses (UW/University Plaza, Uptown Waterloo/Laurier, Downtown Kitchener, Fairview/South Kitchener) and cache raw output locally (`apify_ubereats_raw.json`), with `--dataset-id`, `--input-file`, `--dry-run` and `--overwrite` CLI flags.
   - Normalize store names (stripping accents and branch suffixes like "(University Ave)") and match stores to `kw_restaurants.json` using Haversine proximity and token/containment similarity, then propagate menus across sibling KW chain branches.
   - Merge structured dishes and dish photos into `kw_restaurants.json` and patch Supabase.

3. **Additive free menu enrichment (`~Scripts/enrich_missing_menus.py`):**
   - Target only restaurants still missing `menu_items` so existing verified/Uber Eats menus stay intact.
   - Stage 1: crawl official websites and linked ordering portals (`toasttab.com`, `square.site`, `popmenu.com`, `gloriafood.com`, `bentobox.com`, etc.), extract JSON-LD / embedded JSON / HTML dishes, parse `.pdf` menus (using `pypdf`/`pdfplumber` if installed or a pure-Python FlateDecode fallback), and collect candidate `menu_photo_urls`.
   - Stage 2: query Google Places `searchText` for remaining gaps to discover missing websites and extract real dish names mentioned in customer reviews (`--skip-google` to bypass).
   - Stage 3–4: propagate newly found menus to sibling KW branches and sync to Supabase.

4. **Full-catalog visual menu collector & PDF renderer (`~Scripts/collect_menu_photos.py`):**
   - Scan all ~450 restaurants (not just those missing text `menu_items`) and clean existing `menu_photo_urls` by stripping HTML entities and rejecting known false positives (Wix assets, mega-menus, logos, hero strips).
   - Crawl `/menu` subpages, iframes, embeds, Google Drive/Dropbox links, `<picture>` sources and CSS backgrounds, deduplicating fetches across chain branches.
   - Download food-menu PDFs (skipping allergen/nutrition/policy docs), render up to 4 WebP pages per restaurant via PyMuPDF + Pillow, and upload idempotently to the Supabase Storage `menu-photos` bucket.
   - Verify direct image URLs for HTTP 200, readable dimensions (>= 320 px min side, >= 480 px max side) and aspect ratio, deduplicate CMS-resized variants, propagate across sibling KW branches, and sync `menu_photo_urls` to Supabase.

**Ownership:** Josh chose the multi-source scraping strategy, Apify actor/workflow, non-hallucination constraints, and false-positive filters, then ran the scripts, inspected match coverage and visual menu outputs, and reviewed the diffs; Gemini (Gemini CLI / Antigravity in IntelliJ) wrote and iterated on the Python scripts.
