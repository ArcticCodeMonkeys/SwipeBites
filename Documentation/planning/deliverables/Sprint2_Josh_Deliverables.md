# Sprint 2 (MVP) Deliverables Plan: Database & Data Collection

## Overview
As the Database & Data Collection lead for Sprint 2, your primary goal is to establish the foundation of the SwipeBites backend using **Supabase (PostgreSQL)**. Since SwipeBites is a Kotlin Multiplatform (KMP) project utilizing a Ktor backend, you will integrate Supabase into the server to handle persistent storage for the MVP. You will also collect restaurant data for the Kitchener-Waterloo area based on Savit's algorithm requirements.

## 1. Supabase Setup & Architecture
- [ ] **Create a Supabase Project:** Head over to [Supabase](https://supabase.com/) and spin up a new project. Grab your `Project URL` and `anon`/`service_role` API keys.
- [ ] **Integrate the Kotlin SDK:** Add the `io.github.jan-tennert.supabase:postgrest-kt` and `io.github.jan-tennert.supabase:gotrue-kt` dependencies to your Ktor `Server` or `Shared` module in the `module.yaml` file to talk to Supabase.
- [ ] **Ktor Server Integration:** Initialize the Supabase client inside `../../../Server/src/main.kt`. This client will be used when clients send their websocket/REST messages to save or fetch data.

## 2. Database Schema Design (PostgreSQL)
You need to design relational tables that support Savit's recommendation vectors. 

**Users Table (`public.profiles`)**
*Supabase has built-in Auth (`auth.users`), but it's best practice to create a public profiles table linked to it.*
- **Fields**: `id` (UUID, Primary Key, Foreign Key to `auth.users.id`), `email` (Text), `display_name` (Text), `created_at` (Timestamptz).

**Locations Table (`public.locations`)**
*Stores the restaurant data for the swipe cards and algorithm feature vectors.*
- **Fields**: 
  - `id` (UUID, Primary Key)
  - `name` (Text)
  - `photo_url` (Text)
  - `address` (Text)
  - `latitude` (Float8)
  - `longitude` (Float8)
  - `price_level` (Int or Text)
  - `rating` (Float4)
  - `hours_of_operation` (JSONB)
  - `cuisine_tags` (Text Array) — e.g., `['Italian', 'Pizza']`
  - `dietary_flags` (Text Array) — e.g., `['Vegan', 'Halal', 'GF']`

## 3. Data Collection Workflow (The "Savit-Approved" Hybrid Approach)
Since the recommendation algorithm relies heavily on hard constraints (Dietary) and soft filters (Cuisines), you will use a multi-stage ingestion approach. *Note: You've elected to use Google Places over Foursquare for the primary data.*

- [ ] **Step 1: Google Places API (Primary Data)**
  - Write a script to query `places.googleapis.com/v1/places:searchNearby` with a KW location center.
  - Use **Field Masking** (`places.displayName,places.photos,places.rating,places.priceLevel,places.regularHours,places.primaryType`) to keep API calls cheap and within your $200 free tier.
  - This step seeds the DB with the UI requirements (Photos, Rating, Price, Hours, and basic Cuisine categories).
- [ ] **Step 2: Overpass API / OpenStreetMap (Dietary Flags)**
  - Query the OpenStreetMap Overpass API for the KW bounding box to find restaurants with `diet:*` tags (e.g., `diet:vegan=yes`, `diet:halal=yes`).
  - In your script, match these OSM results against your Google Places data using **name + coordinates**.
  - Append these dietary flags into the `dietary_flags` array column.
- [ ] **Step 3: Manual Review (Quality Assurance)**
  - For the ~20-30 most popular KW restaurants, check if dietary info is missing from both sources.
  - Manually tag them in the Supabase UI. This is a one-time effort to ensure the cold-start algorithm has enough data to work with when filtering by dietary restrictions.

## 4. Data Ingestion (Seeding Supabase)
- [ ] **Bulk Insert:** Connect your fetch script directly to your Supabase database using the `service_role` key and bulk-insert the cleaned restaurant data into the `locations` table.
- [ ] **Verify Vectors:** Ensure the `cuisine_tags` and `dietary_flags` formats align exactly with what Savit's algorithm expects (he requires them for cosine similarity scoring in Stage 2 of the pipeline).

## Collaboration Sync
- **With Carter (Web/Profiles):** Coordinate with him so he can use the Supabase Auth Kotlin SDK in the `App` module to handle logins.
- **With Savit (Algorithm/Server):** Review your finalized `cuisine_tags` and `dietary_flags` schema with Savit, as these become the literal feature vector dimensions described in the Architecture doc.
