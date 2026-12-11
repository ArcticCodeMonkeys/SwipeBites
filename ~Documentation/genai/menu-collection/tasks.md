# Menu and menu-photo collection: tasks

*Reconstructed in December 2026 from commits `6095531`, `7ea313a`, `cc3a43e` and `001ea18`.*

**Initial website scraping & multi-photo galleries (`6095531`, 2026-11-05)**
- [x] `collect_menus.py`: fetch `websiteUri` and multi-photo arrays from Google Places with retry, scrape JSON-LD and HTML dish+price menus under a strict non-hallucination policy, and patch `public.locations` in Supabase.
- [x] Update `~Scripts/.gitignore` for local cache/artifact files.

**Apify Uber Eats integration & free gap-filling enrichment (`7ea313a`, 2026-11-20)**
- [x] `collect_apify_menus.py`: integrate the Apify Uber Eats actor across four KW anchor zones with `--dataset-id`, `--input-file`, `--dry-run`, and `--overwrite` modes; add fuzzy name/distance matching and sibling-branch propagation; cache raw output in `apify_ubereats_raw.json`.
- [x] `enrich_missing_menus.py`: build the 4-stage additive pass (website + external ordering portals + PDF menu parser, Google Places review dish extraction, sibling-branch propagation, and Supabase sync) for restaurants still missing `menu_items`.

**Full-catalog menu photos & PDF-to-WebP rendering (`cc3a43e`, `001ea18`, 2026-12-03)**
- [x] `collect_menu_photos.py`: audit and clean existing `menu_photo_urls`, crawl all ~450 restaurant sites for menu images and PDFs, render food-menu PDFs to WebP (up to 4 pages) via PyMuPDF + Pillow, upload to Supabase Storage (`menu-photos` bucket), validate image dimensions/aspect ratios, propagate across KW chain branches, and sync to Supabase (`cc3a43e`).
- [x] Expand `BAD_IMAGE_PATTERNS` in `enrich_missing_menus.py` to filter out Wix UI assets, mega-menu/hero banners, and promo/gift-card/flyer images (`001ea18`).
