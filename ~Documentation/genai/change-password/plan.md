# Change password: plan

*Reconstructed on 2026-12-11 from the Claude Code session of 2026-12-07 and commit `5ed5ff5`.*

1. **Which accounts:** Supabase Auth stores the passwords, and Google-only accounts don't have one. Use the account's sign-in identities to tell them apart.
2. **Email accounts:** ask for the current password and check it by signing in with it, so someone at an unlocked device can't change it. Then save the new one.
3. **Google accounts:** show a note that the password is managed by Google, instead of the button.
4. **State** (`PasswordViewModel`): check the form before sending anything and turn Supabase's errors into readable messages. It goes through a backend interface, so it can be tested with a fake.
5. **UI:** `ChangePasswordDialog`, opened from `SettingsScreen`.
