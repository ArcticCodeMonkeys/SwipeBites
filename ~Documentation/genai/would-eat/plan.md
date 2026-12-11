# Would Eat list: plan

*Reconstructed on 2026-12-11 from the Claude Code session of 2026-12-01 and commit `f347db1`.*

1. **Storage** (`~Scripts/migrations/005_would_eat.sql`): replace the names in `profiles.swipes` with a `would_eat` table keyed on location ID, since a name can't tell two locations of a chain apart. RLS lets each user see and change only their own rows.
2. **Queries** (`Shared/src/WouldEat.kt`): load, add, remove, and a case-insensitive name search.
3. **State** (`WouldEatViewModel`): goes through a backend interface, so it can be tested with a fake.
4. **UI:** `WouldEatModal` for searching and editing, and `RestaurantCardOverlay` for the card.
5. **Engine:** load each member's list on join. Saved restaurants they haven't swiped on lift the group score and count as likes for collaborative filtering.
