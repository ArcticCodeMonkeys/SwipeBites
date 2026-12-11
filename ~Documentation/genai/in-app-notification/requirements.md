1. Display a floating pop-up notification in the top-right corner whenever a user receives a new session invite while signed in.

2. Reuse existing inbox polling and state logic rather than adding new backend endpoints.

3. Auto-dismiss the banner after 4 seconds or allow manual dismissal via a close button.

4. Tapping the banner must open the existing Join/Dismiss modal.

5. Suppress the pop-up banner if notifications are toggled off in Settings, the user is signed out, or the Inbox modal is already open.