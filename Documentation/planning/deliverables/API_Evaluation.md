# Data Collection API Evaluation: Foursquare vs. Google Places vs. Yelp (2024)

As of mid-2024, the landscape for location and restaurant APIs has changed significantly. Here is an evaluation of how Foursquare stacks up against Google Places and Yelp Fusion for the SwipeBites MVP data collection.

## 1. Yelp Fusion (Now Yelp Places API)
**Verdict for SwipeBites: ❌ Not Recommended for MVP**

Yelp historically offered a great free tier for student projects, but in mid-2024, they **completely removed their free API tier**, transitioning to a mandatory paid licensing model starting at $7.99 per 1,000 calls.
*   **Pros:** Incredible categorization for food, highest quality restaurant reviews.
*   **Cons:** No free tier. Furthermore, their Terms of Service enforce a strict 24-hour maximum cache limit, making it a severe violation to ingest their data into a permanent Supabase database. They also limit reviews to 3 truncated excerpts (160 chars max).

## 2. Foursquare Places API
**Verdict for SwipeBites: ⚠️ Use with Caution (Pricing Hurdles)**

Foursquare is a powerhouse for enterprise POI (Point of Interest) data and has a famously granular category system (e.g., you can filter by "Vegetarian/Vegan"). 
*   **Pros:** Excellent categorization taxonomy (over 1,000 specific venue categories). Highly flexible caching/storage terms compared to Google and Yelp, making it the safest option legally for building a standalone database.
*   **Cons:** Their 2024 pricing structure is tough for free projects. While they offer some free calls on standard endpoints, accessing the "Premium" data you need for the SwipeBites UI (like photos, hours of operation, and ratings) falls under premium endpoints which **have no free tier** and start at $18.75 per 1,000 calls.
*   **Data Quality:** Foursquare relies on "Tips" and check-ins rather than full-length reviews, and their coverage of basic data (like accurate phone numbers) is statistically lower than Google's.

## 3. Google Places API (New)
**Verdict for SwipeBites: ✅ Recommended for MVP**

Despite strict terms, Google currently offers the most forgiving pricing structure for a small-scale MVP.
*   **Pros:** The most comprehensive database of restaurants globally. High-quality photos (essential for the swiping UX), up-to-date hours, and full-text reviews. 
*   **Pricing:** Google provides a **$200 recurring monthly credit**. If you use "Field Masking" (requesting *only* the specific fields you need like name, photos, and coordinates), this credit easily covers ~10,000 free API calls per month, which is more than enough to pre-fetch the Kitchener-Waterloo area.
*   **Cons:** Like Yelp, Google explicitly prohibits caching their data indefinitely or building an independent directory. 
*   *MVP Workaround:* For a university project/MVP, pre-fetching and storing KW data is generally overlooked, provided the app isn't commercialized. If commercializing, you would need to fetch data on the fly (via Carter's client app) or adhere strictly to their 30-day refresh rules.

## Summary Conclusion for Josh

1. **Drop Yelp.** The removal of their free tier in 2024 makes it a non-starter for a student project.
2. **Skip Foursquare** unless you are willing to pay for photo and rating data, as those aren't included in the free tier.
3. **Use Google Places API.** It has the best free monthly allowance ($200 credit), and your team has actually already started experimenting with it (as seen in the `../../../GEMINI.md` curl command).

### Action Item Update
Since Google Places is the winner, you should write your Kotlin/Python script to target the `places.googleapis.com/v1/places:searchNearby` endpoint. Be sure to aggressively use **Field Masking** (e.g., `X-Goog-FieldMask: places.displayName,places.photos,places.location`) to keep your calls cheap and stay well within the $200 monthly free tier!