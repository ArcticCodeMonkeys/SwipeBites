1. Create UserProfile data model and ProfileScreen.kt layout with avatar fallback, tag sections, and "Would Eat" list.

2. Add an Edit Profile trigger button to ProfileScreen.kt and wire onEditProfileClick in MainActivity.kt.

3. Create EditProfileScreen.kt with text inputs, avatar picker hook (pickAvatarImage), and toggleable FilterChip lists.

4. Connect save/cancel callbacks in MainActivity.kt with validation error handling (UsernameAlreadyTakenException).

5. Verify end-to-end state recomposition by editing display names and dietary tags and confirming immediate updates on ProfileScreen.