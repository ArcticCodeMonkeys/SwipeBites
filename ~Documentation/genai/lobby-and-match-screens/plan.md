1. Hoist sessionId, status, and isConnecting out of JoinScreen so that retry logic (connectToSession) and server responses control UI states.

2. Use AnimatedContent with horizontal slide transitions for base screens (JoinSession and Profile) paired with a bottom BaseScreenNavigation switcher bar.

3. Reuse RestaurantCardView inside MatchFoundScreen over a full-screen secondary (Basil Green) surface to visually distinguish a match from normal swiping.