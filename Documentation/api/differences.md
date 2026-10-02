# Restaurant API Comparison: Yelp Fusion vs. Google Places

When building a Tinder-style swiping app for restaurants (like SwipeBites), choosing the right API for fetching location data, photos, and ratings is critical. Below is a breakdown of the pros and cons of the two leading options, followed by potential alternatives.

---

## 1. Yelp Fusion API

The Yelp Fusion API taps directly into Yelp's highly specialized database of restaurants, cafes, and local businesses.

### Pros
* **Direct Image URLs**: Yelp provides direct, ready-to-load `.jpg` links right in the `Nearby Search` response. For a Tinder-style UI, this is incredible because you don't need to make extra network requests just to render the card's photo.
* **Food-First Focus**: The data is heavily curated for restaurants. Price tiers (`$$$`), diet categorizations (e.g., "Vegan", "Halal"), and transaction options ("delivery", "pickup") are perfectly formatted and readily available.
* **Cost**: Very generous free tier (typically 5,000 API calls per day), making it arguably the best choice for bootstrapping a side project or startup without immediate capital.

### Cons
* **Geographic Limitations**: Yelp's dominance is largely restricted to the US and Canada. If you want to launch your app internationally (Europe, Asia, etc.), Yelp's data will be very sparse.
* **Photo Limits**: Yelp limits you to a maximum of 3 photos per restaurant, even if you call the dedicated `Business Details` endpoint. If you want users to tap a card and scroll through 10+ pictures, Yelp natively will not support it.
* **Strict Caching Terms**: Yelp’s Terms of Service strictly forbid saving their payload data into your own persistent database (except for caching business IDs). This eliminates many backend database caching architectures.

---

## 2. Google Places API

The Google Places API is a powerhouse connected to Google Maps, providing access to millions of businesses and points of interest globally.

### Pros
* **Global Coverage**: Google has unmatched international data. A food app built on Google Places works perfectly in Tokyo, London, and New York out of the box.
* **Data Depth & Photos**: Google allows you to fetch up to 10 user-uploaded photos per place, giving users much more visual variety. You also get deep data like "Popular Times" (busy hours).
* **Location Accuracy**: Unbeatable precision for exact map coordinates, address formatting, and distance calculations.

### Cons
* **The "Two-Step" Photo Problem**: Google *does not* give you a direct image URL in the initial search response. Instead, it gives you a `photo_reference` string. To display the photo in your app, your app must make a *second* API call using that string to request the actual image. This adds latency and drastically complicates pre-fetching logic for swiping cards.
* **Pricing**: It is expensive. You get a $200 free monthly credit, but calling the Places endpoint *plus* calling the Photos endpoint multiple times per restaurant will burn through that credit very quickly under heavy app usage.
* **Generic Data**: Google Places includes everything (dentists, gas stations, parks). While you can filter text searches, trying to restrict results strictly to "food only" can sometimes yield slightly noisy or generic results compared to Yelp's food-first focus.

---

## Potential Alternatives

If neither Google nor Yelp fits your exact architecture or business constraints, consider these alternatives for POI (Point of Interest) data:

1. **Foursquare Places API**
   * **Why it's good:** Foursquare pivoted their business model to B2B data-selling, powering apps like Uber, Twitter, and Snapchat. They have fantastic, clean restaurant data, direct photo links, and very deep categorization.
   * **Cost:** Generous free tier for developers (similar $200/month credit as Google, but generally cheaper per-request).

2. **TripAdvisor API**
   * **Why it's good:** If the app is leaning heavily toward *travelers* or higher-quality dining rather than fast food, TripAdvisor gives you access to their massive repository of traveler reviews and rating badges.
   * **Cost:** Free tier available, but has stricter approval and review processes for production apps.

3. **OpenStreetMap (Overpass API)**
   * **Why it's good:** It is completely free and open-source. There are zero rate limits if you run your own instance, and you can cache the database permanently without TOS violations.
   * **The Catch:** OSM is great for coordinates and names, but it **lacks photos and reviews**. You would have to combine OSM with a secondary service (like a web-scraper or a UGC pipeline) to source the actual food images required for the swipe cards.
