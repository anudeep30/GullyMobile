# Changelog

## 1.1.0
- Rewritten from the `service.sk` Skript as a standalone Paper plugin (no Skript needed). Everything the Skript did still works.
- **Fixed:** removing a tower never worked. `removetower` now works by looking at the tower, by standing within `remove-radius` of it, or by ID.
- **New:** `/gullymobile list` shows every tower with its ID, world, X/Y/Z and your distance to it.
- **New:** `/gullymobile import` lets you pick towers from the old Skript file to bring across, or add towers by number, Skript identifier or coordinates. Nothing is imported automatically.
- **New:** Pro and Global plans show 5G+ at 4–5 bars and never show LTE.
- **New:** when you're about to lose signal, 1 bar blinks in the action bar (all plans).
- **Security:** phones can no longer be faked by renaming a recovery compass in an anvil. Phones handed out earlier keep working.
- **Performance:** the signal loop is about 4–13× faster than the first plugin version, with exactly the same output.
- Bedrock (Geyser/Floodgate) friendly: every clickable chat button also has a typed command.
