# Gully Mobile

A lightweight [Paper](https://papermc.io) plugin that simulates a mobile phone network.
Technicians place cell towers, players carry phones on different plans, and each phone shows live signal bars based on the distance to the nearest tower its plan can use.

- Signal bars in the **action bar** and on the phone's lore, updated every 2 seconds
- Three plans: **Basic** (domestic towers), **Pro** (+ wilds), **Global** (+ nether)
- **5G+** on Pro/Global at 4–5 bars, plus a blinking last bar when you're about to lose signal
- Tower list with coordinates, removal by ID or by looking at the tower
- Optional import of towers from the old `service.sk` Skript version
- Phones can't be faked by renaming a compass in an anvil
- Works for **Bedrock players** through Geyser + Floodgate (everything clickable also has a typed command)
- Very cheap to run: about 0.1 ms every 2 seconds with 50 players all holding phones

## Requirements
| | |
|---|---|
| Server | **Paper 26.3** (tested on build 277). Forks of Paper such as Purpur should work too. |
| Java | **25** or newer (Paper 26.3 already requires this) |
| Dependencies | None |

## Install
1. Download `GullyMobile-<version>.jar` from the [**Releases**](../../releases) page.
2. *(Optional)* Check the download: the release page lists the SHA-256 checksum, and it's also in `GullyMobile-<version>.jar.sha256`.
   - macOS / Linux: `shasum -a 256 GullyMobile-<version>.jar`
   - Windows (PowerShell): `Get-FileHash GullyMobile-<version>.jar -Algorithm SHA256`
3. Put the jar in your server's `plugins/` folder and restart the server.
4. Give yourself a phone with `/gullymobile spawnplan global`, look at a block, run `/gullymobile addtower domestic`, and walk around.

> [!NOTE]
> Moving from the old Skript version (`service.sk`)? Rename it to `-service.sk` so Skript stops loading it. Then use `/gullymobile import` to bring your old towers across. Nothing is imported automatically. Phones handed out by the Skript keep working.

## Commands
Everything is under `/gullymobile`.

**Everyone** can use `/gullymobile list [domestic|wilds|nether]` to see every tower's type, world, X/Y/Z and their distance to it. Regular players see a plain list with nothing to click.

Every other command is for **OPs** and players on the **technician whitelist**.

| Command | What it does |
|---|---|
| `admin <add\|remove> <player>` | Add or remove a technician (OP only). Bedrock players' names start with `.` |
| `addtower <domestic\|wilds\|nether>` | Register the block you're looking at as a tower |
| `removetower` | Remove the tower you're looking at, or else the nearest one within `remove-radius` |
| `removetower <id>` | Remove a tower by its ID (works from anywhere, including the console) |
| `list [type]` | For technicians the list also shows each tower's ID, and clicking a line fills in its remove command |
| `import ...` | Import towers from the old Skript file (see below) |
| `spawnplan <basic\|pro\|global> [qty]` | Give yourself phones |
| `clear` then `clear confirm` | Delete **all** towers. `clear` only warns and shows how many towers there are. You then have 30 seconds to type `clear confirm` |

### Importing towers from the Skript version
1. `/gullymobile import` lists every tower in the old Skript file with a checkbox.
2. Tick towers by clicking them, or by typing `/gullymobile import select 1 3 5-7`.
   - `select all`, `select wilds` and `deselect 3` also work.
3. Click **[Import selected]**, or type `/gullymobile import confirm`.
   - **[Cancel]** or `/gullymobile import cancel` clears the selection without importing anything.

To import directly, without the list:
- By number: `/gullymobile import 2 4 7`
- By old Skript identifier: `/gullymobile import domestic::1`
- By coordinates: `/gullymobile import <type> [world] <x> <y> <z>`. `~` means your own position.

If any item in a direct import isn't recognised, the whole command is cancelled. Towers that already exist are skipped.

## How the signal works
- The phone (a recovery compass named "Gully Mobile") must be in your **main hand**.
- Bars = `round((1 − distance / max-range) × 5)`, using the nearest tower your plan can use.
  - Basic uses domestic towers. Pro adds wilds. Global adds nether.
- Past `max-range` you get **No Service**.
- Bar colours (all plans): **red** at 1 bar, **orange** at 2 bars, **green** at 3 or more.
- The action bar shows the carrier name **Gully Mobile**, then the bars and the network label.
- Network label:
  - Basic shows **LTE** below 2 bars and **5G** otherwise.
  - Pro and Global show **5G+** at 4–5 bars and **5G** otherwise.
- When the signal would drop to 0 bars, 1 red bar **blinks** in the action bar until you're out of range.
- Phones carry a hidden tag, so renaming a normal compass "Gully Mobile" in an anvil does nothing.
  - Renaming a real phone keeps it working, as long as the name still contains "Gully Mobile".
  - The plan can't be changed by renaming.

## Configuration
`plugins/GullyMobile/config.yml`:
```yaml
max-range: 200        # signal range in blocks
remove-radius: 5      # how close /gullymobile removetower (no ID) needs you to be
import:
  source-file: plugins/Skript/variables.csv   # where /gullymobile import reads from
  map-missing-worlds: true                     # use this server's nether/end if the old world name doesn't exist
```
Towers and technicians are saved in `plugins/GullyMobile/data.yml`.

## Bedrock players (Geyser / Floodgate)
The plugin works without changes. Bedrock players can't click chat messages, so every clickable button also has a typed command, as shown above. Phones, lore and action-bar signal all display on Bedrock.

## Building from source
You need a JDK (any version Gradle can run on). Gradle downloads JDK 25 itself if you don't have it.
```bash
git clone <this repository>
cd GullyMobile
./gradlew build          # Windows: gradlew.bat build
```
The plugin ends up in `build/libs/GullyMobile-<version>.jar`.
The build is reproducible: with the same JDK version it produces a byte-identical jar, so you can compare its checksum with the release.

## License
[MIT](LICENSE)
