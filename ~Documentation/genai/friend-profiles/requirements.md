# Friend profiles: requirements

*Written on 2026-12-10, from the Claude Code session that built the feature (GitLab issue #45).*

1. From the friends list, open a friend's profile: photo, name, location, preferences, dietary restrictions and their Would Eat list.
2. Only **accepted friends** can see someone's Would Eat list. Search results and pending requests can't.
3. The friend's email must not be sent to the client.
4. Tapping a restaurant on their list opens its card, as on your own profile.
5. Reuse the existing profile layout instead of building a second one.
6. A slow load must never show the wrong person's profile.
7. Follow-up, the same day: the Preferences, Dietary Restrictions and Would Eat sections open and close with an arrow, on both profiles. Profiles open from a **View** button rather than by clicking the row.
