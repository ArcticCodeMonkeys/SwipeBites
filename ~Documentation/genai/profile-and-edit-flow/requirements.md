We had several ideas, but had difficulty implementing them all without causing bugs. To ensure that every error was fixed, Gemini was prompted with ideas and useful features on how to tackle the bugs (without directly asking for an implementation). Additionally, Gemini provided additional ideas that would strengthen the profile.

1. Build a read-only ProfileScreen displaying the user's avatar/initials, username, location, food preferences, dietary restrictions, and saved "Would Eat" restaurants.

2. Build an interactive EditProfileScreen allowing users to update their display name, location, avatar image, food preference tags, and dietary restriction tags.

3. Ensure state updates immediately trigger UI recomposition when saving changes or canceling edits.