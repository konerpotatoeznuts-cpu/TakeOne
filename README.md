# 🎬 TakeOne

Tools for filming scripted SMP videos on **Paper 26.2** (works with Geyser/Floodgate).

## Install

1. Build the jar (see **Building** below) and put `TakeOne-1.0.0.jar` in `plugins/`.
2. **Recommended:** install [PacketEvents](https://modrinth.com/plugin/packetevents). Without it, crews still glow, but protagonists will see the glow too.
3. If you use Geyser + Floodgate, TakeOne finds them on its own. Bedrock players get colored nametags and particles, because Bedrock can't show the glow outline.
4. Restart the server.

## Building (GitHub Actions)

1. Make a GitHub repo and upload this whole folder (including `.github/`).
2. Open the **Actions** tab and wait for **Build TakeOne** to finish (or click *Run workflow*).
3. Open the finished run and download the **TakeOne** artifact. The jar is inside.

Local build: `gradle build` with JDK 25. The jar ends up in `build/libs/`.

## Commands

All commands need `takeone.director` (ops have it by default). Protagonists can use them too, unless you turn off `protagonists-are-directors`.

### Roles
| Command | What it does |
|---|---|
| `/role protagonist add <player>` | Makes them the protagonist (the person recording). They don't see glow, crew nametags, boss bars, or chat while recording. |
| `/role bg add <player>` | Makes them a background character. |
| `/role <protagonist\|bg> remove <player>` | Takes the role away. |
| `/role list` / `/role clear <player>` | Shows everyone's role / removes someone's role. |

### Crews (teams)
| Command | What it does |
|---|---|
| `/crew create <name> [color]` | Makes a crew. If you skip the color, it picks the next unused one. |
| `/crew set <player> <crew>` / `/crew remove <player>` | Puts a player in a crew / takes them out. |
| `/crew color <crew> <color>` | Changes the crew's color. |
| `/crew friendlyfire <crew> on\|off` | Turns crew-mate damage on or off. Off by default. |
| `/crew glow <crew> on\|off` | Turns the glow on or off. |
| `/crew list` / `/crew info <crew>` / `/crew delete <crew>` | Lists crews / shows one crew / deletes one. |

**Who sees what:** Java players see a glow in the crew's color. Bedrock players see a colored nametag and colored particles. Protagonists see nothing, so the footage looks natural.

### Freeze
`/freeze <target>` and `/unfreeze <target>` stop players from moving (they can still look around). Frozen players see a **❄ FROZEN** boss bar.

### Recording
| Command | What it does |
|---|---|
| `/recording start [seconds]` | Runs a 3-2-1 countdown, shows **ACTION!**, then a **● RECORDING · Take N · timer** boss bar for everyone except protagonists. |
| `/recording stop` (or `cut`) | Ends the take. |
| `/recording mark <note>` | Saves a note with the current take time, like "good line here". |
| `/recording log` / `status` / `resettakes` | Shows recent log lines / the current take / resets the take counter. |

Every take is written to `plugins/TakeOne/takes.log` with timestamps, along with marks, dialogue lines, and scenes that ran.

### Cues, marks, places
| Command | What it does |
|---|---|
| `/cue <target> <message>` | Sends actors a private direction (subtitle, action bar, chat, and a ding). |
| `/mark set <name>` | Saves the spot you're standing on, including which way you face. |
| `/mark assign <player> <mark>` | Gives a player their starting spot. |
| `/places [target]` | Teleports everyone to their assigned spots. |
| `/mark list` / `tp` / `remove` / `unassign` | Manages marks. |

### Scenes (timeline)
Build a timeline of actions in-game:
```
/scene create intro
/scene add intro 0 freeze all
/scene add intro 0 sound minecraft:music_disc.otherside 1 1
/scene add intro 2 say Narrator Long ago, on this SMP...
/scene add intro 5 say Steve We need to get to the castle.
/scene add intro +2 cue red_team Run toward the gate NOW
/scene add intro +0 unfreeze all
/scene play intro
```
**Timing:** `2.5` means 2.5 seconds in. `+2` means 2 seconds after the last step. `now` uses a live clock you start with `/scene capture <scene>`, so you can drop steps in while you rehearse.

**Actions:** `say <speaker> <text>` (use `_` for spaces in names), `subtitle`, `chat`, `title <text> | <subtitle>`, `sound <key> [vol] [pitch]`, `stopsound [key]`, `cue <target> <text>`, `freeze`/`unfreeze <target>`, `places [target]`, `record start|stop|mark <note>`, `command <console command>`.

**Editing:** `/scene show <scene>` lists the numbered steps. Then use `/scene remove <scene> <#>`, `/scene shift <scene> <#> <seconds>`, or `/scene stop <scene|all>`.

**Triggers** (`/scene trigger <scene> <trigger>`):
- `record-start` / `record-stop`: runs when a take starts or stops
- `every:300`: runs every 300 seconds
- `mark:<mark>:<radius>`: runs when an actor walks onto that mark

Text supports MiniMessage colors, for example `<red>`, `<bold>`, `<gradient:gold:red>`.

### Targets
Anywhere a command asks for a `<target>`, you can use:

| Target | Who it means |
|---|---|
| `all` | everyone except protagonists |
| `everyone` | everyone online |
| `bg` | background characters |
| `protagonist` | protagonists |
| a crew name | everyone in that crew |
| a player name | just that player |

## Example shoot
```
/crew create Knights red        /crew create Rebels blue
/crew set Alex Knights          /crew set Sam Rebels
/role protagonist add Steve     /role bg add Alex   /role bg add Sam
/mark set gate   /mark assign Alex gate   ...
/places all
/freeze all
/recording start
/unfreeze all
... act ...
/recording stop
```

## Notes
- Protagonists get their own scoreboard so crew nametags are hidden from them. This means sidebar or tab plugins that use scoreboards may not show for protagonists.
- Freezing works on Bedrock too: TakeOne sets walk speed and jump to 0, with a movement check as a backup.
- Coming in phase 2: NPC actors, recorded replays, and mob actors.
