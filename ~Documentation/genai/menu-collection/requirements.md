# Menu and menu-photo collection: requirements

*Reconstructed in December 2026 from commits `6095531`, `7ea313a`, `cc3a43e` and `001ea18`, and the script headers.*

**Context (2026-11-05 to 2026-12-03):** Menu integration was a stretch goal: tapping a restaurant card should show real dishes, prices, food photos, and visual menu pages before the group decides. Most local Kitchener-Waterloo restaurants do not expose a single standard menu format—some publish HTML or JSON-LD menus, others host PDFs or images, and many only list structured menus on delivery platforms like Uber Eats.

**Requirements:**
1. **No hallucinated or fallback menus:** never fabricate generic chain or cuisine menus. Populate `menu_items` only from verified sources (official websites, Uber Eats, PDF menus, ordering portals, or dishes explicitly named in diner reviews); leave `menu_items` as `null` when nothing real can be extracted.
2. **Multi-photo food galleries and website links:** fetch `websiteUri` and multiple Google Places food photos (`photo_urls`) per restaurant so cards without scraped text menus still have visuals and a `menu_url`.
3. **Structured menu scraping via Apify:** ingest structured menus and dish photos from an Apify Uber Eats scraper across Kitchener-Waterloo delivery zones, fuzzy-matching stores to `~Scripts/kw_restaurants.json` and supporting local cached replays (`--input-file`, `--dataset-id`, `--dry-run`) to avoid spending extra API credits.
4. **Zero-cost enrichment for remaining gaps:** add an additive pass for restaurants still missing `menu_items` without overwriting existing verified menus—scraping linked ordering platforms (Toast, Square, Clover, Popmenu, GloriaFood, etc.), parsing PDF menus, mining dishes from Google Places reviews, and propagating menus across sibling KW chain branches.
5. **Verified visual menu images (`menu_photo_urls`):** scan the full ~450-restaurant catalog for readable menu images and render PDF menus into WebP pages uploaded idempotently to Supabase Storage (`menu-photos` bucket), filtering out UI icons, logos, Wix placeholders, hero banners, and non-menu PDFs (allergen/nutrition/policy docs).
6. **Direct Supabase sync:** patch `photo_urls`, `menu_items`, `menu_url` and `menu_photo_urls` back to `public.locations` safely and support `--dry-run` and `--sync-only` modes.
