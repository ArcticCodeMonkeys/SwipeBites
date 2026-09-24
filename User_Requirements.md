# User Requirements

## 1. User Profile
**Typical User:** University/highschool students or young adults (ages 16–30) who frequently eat out in groups. 


**The Problem Solved:** Deciding where to eat in a group often devolves into endless group-chat debates, especially when trying to accommodate different tastes and dietary restrictions (Vegan, Halal, allergies). SwipeBites solves this by gamifying the decision process, automatically filtering out incompatible restaurants, and instantly finding the overlapping consensus without the social friction of rejecting a friend's suggestion.

## 2. Personas

**Persona 1: Sarah, The Organizer (Host Role)**
* **Bio:** 21-year-old 3rd-year CS student at UW. She is highly social and usually the one who coordinates weekend dinners for her study group.
* **Goals:** She wants a fast, democratic way to get her friends to agree on a restaurant so she can stop managing a chaotic group chat and just make a reservation.
* **Frustrations:** Hates when she suggests 5 different places and nobody gives a straight "yes" or "no" answer.
* **Tech Knowledge:** Well versed. Always on her phone, uses apps for everything.

**Persona 2: Omar, The Dietary Restricted Friend (Participant Role)**
* **Bio:** 20-year-old 2nd-year student. Omar strictly eats Halal food. 
* **Goals:** He wants to hang out with his friends but wants to ensure the group picks a place he can actually eat at.
* **Frustrations:** He feels bad being the "buzzkill" who constantly has to shoot down non-Halal restaurant suggestions in the group chat. He wishes the group would only look at places he can eat at from the start.
* **Tech Knowledge:** Intermediate. Comfortable with modern apps, but doesn't like complex setups.

**Persona 3: Jess, The Foodie (Discover Mode User)**
* **Bio:** 24-year-old new grad living in Kitchener. She loves exploring the city and trying new cafes and restaurants.
* **Goals:** She wants to keep a running wishlist of places to try, and wants to see where her friends have been eating lately to get inspiration.
* **Frustrations:** She saves restaurant TikToks and Instagram reels, but constantly forgets about them when it's actually time to go out. 
* **Tech Knowledge:** High. Very active on visual social media.

## 3. Scenarios

**Scenario 1: Planning a Group Dinner (Group Mode)**
* **Overall Objective:** Choose a mutually agreeable restaurant for a group of friends where one member has dietary restrictions.
* **Personas Involved:** Sarah (Organizer) and Omar (Participant).
* **Scenario Description:** Sarah wants to get her study group together for dinner. She opens SwipeBites and creates a new session. She sends the generated lobby code to the group chat. Omar opens the app and enters the code; his profile is already set to strictly filter for Halal options. Once everyone is in, Sarah starts the session. The app's algorithm generates a queue of nearby restaurants, entirely omitting non-Halal places because Omar is in the lobby. Sarah and Omar swipe left ("Won't Eat") and right ("Would Eat") on the restaurant cards. After a minute, they both swipe right on "Lazeez", and the app immediately halts the swiping and flashes a "Match Found!" screen.

**Scenario 2: Building a Wishlist (Discover Mode)**
* **Overall Objective:** Curate a personal list of restaurants and view friends' preferences.
* **Personas Involved:** Jess (The Foodie).
* **Scenario Description:** Jess hears about a great new taco place from a coworker. She opens SwipeBites, searches for the restaurant, and manually adds it to her "Would Eat" profile wishlist. Later that weekend, she has no plans, so she opens the *Discover* tab. She browses her friends' public profiles and notices her friend Sarah also has the taco place on her "Would Eat" list. Jess messages Sarah to go try it together.

## 4. User Stories

**Derived from Scenario 1 (Group Mode):**
* As an **organizer**, I want to **generate a unique lobby code** so that **my friends can quickly join my swiping session.**
* As a **participant**, I want to **save my dietary restrictions to my profile** so that **I don't have to manually check menus every time I eat out.**
* As a **group member**, I want the app to **automatically filter the restaurant queue based on the combined dietary restrictions of everyone in the lobby** so that **no one is presented with unviable dining options.**
* As a **user**, I want to **swipe right or left on restaurant cards** so that **I can quickly and intuitively vote on where I want to eat.**
* As a **group member**, I want to **see a "Match Found" screen as soon as everyone in the lobby swipes right on the same restaurant** so that **the group can stop deciding and start eating.**

**Derived from Scenario 2 (Discover Mode):**
* As a **foodie**, I want to **manually search for and add restaurants to my "Would Eat" list** so that **I can keep track of places I want to try in the future.**
* As a **user**, I want to **browse my friends' profiles in a Discover tab** so that **I can find dining inspiration from people I trust.**
* As a **user**, I want to **see which of my friends share overlapping "Would Eat" locations** so that **I know who to invite when I want to try a specific restaurant.**

