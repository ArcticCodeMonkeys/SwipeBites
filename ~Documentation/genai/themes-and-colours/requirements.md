1. Replace default Material colors and hardcoded Color.White / Color.Gray backgrounds with a cohesive, food-oriented visual palette ("Warm Citrus & Basil").

2. Support both Light Mode (warm alabaster canvas, crisp white cards, coral primary actions, basil green match/dietary accents) and Dark Mode (warm charcoal surfaces to reduce OLED glare).

3. Prevent Android 12+ dynamic wallpaper theming from overriding the brand palette.

4. Ensure all UI screens pull from MaterialTheme.colorScheme tokens rather than inline hex values.