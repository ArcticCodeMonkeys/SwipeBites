1. Hijack FriendsViewModel.setSnapshot(...) to compare incoming FriendsSnapshot.invites against previously seen invite IDs and emit a BannerNotification on _activeBanner.

2. Build InAppNotificationBanner.kt, LaunchedEffect for the 4-second auto-dismiss timer, and custom ImageVector.Builder paths for the bell and close icons.

3. Overlay InAppNotificationBanner inside the root Box of App.kt (Alignment.TopEnd) and set isShowingInbox = true on banner click to reuse FriendInboxModal.