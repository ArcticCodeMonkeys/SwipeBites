# Restaurant API Comparison: Yelp Fusion vs. Google Places

When building a Tinder-style swiping app for restaurants (like SwipeBites), choosing the right API for fetching location data, photos, and ratings is critical. Below is a breakdown of the pros and cons of the leading options, including an analysis of their actual payloads.

---

## 1. Yelp Fusion API

The Yelp Fusion API taps directly into Yelp's highly specialized database of restaurants, cafes, and local businesses.

### Pros
* **Direct Image URLs**: Yelp provides direct, ready-to-load `.jpg` links right in the search response. For a Tinder-style UI, this is incredible because you don't need to make extra network requests just to render the card's photo.
* **Food-First Focus**: The data is heavily curated for restaurants. Price tiers (`$$$`), diet categorizations (e.g., "Vegan", "Halal"), and transaction options ("delivery", "pickup") are perfectly formatted.
* **Cost**: Very generous free tier (typically 5,000 API calls per day).

### Cons
* **Geographic Limitations**: Yelp's dominance is largely restricted to the US and Canada.
* **Photo Limits**: Yelp limits you to a maximum of 3 photos per restaurant via the API.
* **Strict Caching Terms**: Yelp's Terms of Service strictly forbid saving their payload data into your own persistent database.

### 🔍 Payload Analysis (`yelpfusion.json`)
* **Endpoint Called**: Business Search (`/v3/businesses/search`) likely using `term=pizza` and `location=New York`.
* **Fields Returned**: Returns a robust, ready-to-use block containing `id`, `name`, `image_url` (direct link), `categories`, `coordinates`, `price` (e.g., `$$`), `location`, `rating`, and `business_hours` (if requested). No field masking is required to get these fields.

---

## 2. Google Places API (Legacy)

The original Google Places API provided broad, unstructured access to Google Maps POI data.

### Pros
* **Global Coverage**: Google has unmatched international data. 
* **Data Depth & Photos**: Google allows you to fetch up to 10 user-uploaded photos per place.
* **Location Accuracy**: Unbeatable precision for exact map coordinates and distances.

### Cons
* **The "Two-Step" Photo Problem**: Google *does not* give you a direct image URL in the initial search response. Instead, it gives you a `photo_reference` string. To display the photo, your app must make a *second* API call.
* **Pricing**: It is expensive and easy to burn through the $200 free monthly credit.
* **Generic Data**: Results can be slightly noisy compared to Yelp's food-first focus.

### 🔍 Payload Analysis (`placeslegacy.json`)
* **Endpoint Called**: Text Search (`/maps/api/place/textsearch/json`) likely querying `"pizza in New York"`.
* **Fields Returned**: Returns a bulky, default dataset without field masking. Includes `business_status`, `formatted_address`, `geometry`, `name`, `opening_hours`, `place_id`, `rating`, and the crucial `photos` array containing the `photo_reference` string that causes the two-step image loading problem.

---

## 3. Google Places API (New)

Google recently released a revamped "Places API (New)" that changes how data is billed and requested, though it maintains the same underlying database.

### Pros
* **Field Masking Saves Money**: You are only billed for the exact fields you request. If you only need a restaurant's name and rating, you only pay for those fields.
* **Modernized Endpoints**: Cleaner REST endpoints (`searchNearby`, `searchText`) and improved JSON structure.

### Cons
* **Still Has the Photo Problem**: The two-step image fetching process remains. Instead of `photo_reference`, you receive a `name` identifier (e.g., `places/{place_id}/photos/{id}`) which must be passed to a separate `/media` endpoint.

### 🔍 Payload Analysis (`googleplacesnew.json`)
* **Endpoint Called**: Nearby Search (`/v1/places:searchNearby`) or Text Search.
* **Fields Requested (`X-Goog-FieldMask`)**: `places.formattedAddress,places.rating,places.priceLevel,places.displayName`.
* **Fields Returned**: Because of the FieldMask, the response is extremely clean and minimal. It *only* returns the exact fields specified in the header for places (in this case, SF restaurants like Dumpling Home, Burma Love, etc.), drastically reducing payload size and billing costs compared to the Legacy API.

---

## Potential Alternatives

If neither Google nor Yelp fits your exact architecture or business constraints, consider these alternatives for POI data:

1. **Foursquare Places API**: Fantastic, clean restaurant data, direct photo links, and very deep categorization. Generous free tier.
2. **TripAdvisor API**: Access to a massive repository of traveler reviews and rating badges.
3. **OpenStreetMap (Overpass API)**: Completely free, open-source, and cacheable, but **lacks photos and reviews**. Requires a secondary service to source food images.
