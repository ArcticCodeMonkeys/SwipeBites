2026-12 - refer to 94b4b802, 4bc413a3, f4c74a86, bb20b4c7

Colours were initially too basic (lots of monochrome-based colours like white and gray, match found screen was raw green) and hardcoded, which meant we needed a massive upgrade. Gemini was prompted to create a colour template to increase the amount of colours that could be used to transform the UI's designs, then a theme template so that each design utilized a distinct colour, based on several modifications and commands until satisfied (examples of commands were to provide ideas on colour contrast and providing an opinion on which design would fit best).

1. Replace default Material colors and hardcoded Color.White / Color.Gray backgrounds with a cohesive, food-oriented visual palette ("Warm Citrus & Basil").

2. Support both Light Mode (warm alabaster canvas, crisp white cards, coral primary actions, basil green match/dietary accents) and Dark Mode (warm charcoal surfaces to reduce OLED glare).

3. Prevent Android 12+ dynamic wallpaper theming from overriding the brand palette.

4. Ensure all UI screens pull from MaterialTheme.colorScheme tokens rather than inline hex values.