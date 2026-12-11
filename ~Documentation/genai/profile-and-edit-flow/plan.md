1. Separate backend account data (Profile) from UI display formatting (UserProfile with computed initials) via a Profile.toUserProfile() mapper.

2. Render EditProfileScreen inside a modal Dialog over ProfileScreen in MainActivity.kt so cancel/save actions cleanly toggle isEditingProfile without losing background state.

3. Validate non-empty usernames and handle avatar byte uploads before updating the active profile and userProfile states.