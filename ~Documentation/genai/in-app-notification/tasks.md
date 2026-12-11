1. Add BannerNotification, _activeBanner, notificationsEnabled, and dismissBanner() to FriendsViewModel.kt.

2. Update FriendsViewModel.setSnapshot(...) to detect newly arrived SessionInvite records and trigger _activeBanner.

3. Create InAppNotificationsBanner.kt with custom ImageVector.Builder icons (eliminating androidx.compose.material.icons dependency errors under Amper).