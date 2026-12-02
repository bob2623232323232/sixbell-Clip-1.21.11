# Sixbell Clips

Client-side Fabric mod for Minecraft **1.21.11**. Press a key and the last minute is saved as a clip. Open it later and
fly around, see every hitbox, scrub a timeline, or export it as a GIF / video.

## Keys
The three game keys are in **Options > Controls > Key Binds** (Miscellaneous, "Sixbell Clips"). Viewer keys are in the panel under Settings > Keybinds.
| Key | What |
|---|---|
| **K** | Clip now (saves the last 60 s) |
| **J** | Open the settings panel |
| **U** | Open the latest clip |
| Space / arrows / [ ] / C / H / T / Tab | In the viewer: play, step, speed, camera, hitboxes, trails, next player |

## What a clip holds
Every player near you (position, look direction, hitbox, sneak/sprint/hurt, health, held item), chat, your own hits with
the reach distance, and a coarse copy of the terrain around you. Players and hitboxes are always recorded.

## The viewer
Players are drawn with their real skins (looked up from Mojang once and saved in the clip). Pressing W A S D in any camera leaves the player and flies free. Cameras: first person (look around with right mouse), follow, orbit, free (W A S D, E up, Q down). Toggles for hitboxes,
names, trails, look rays, a 3-block reach ring, terrain and a floor grid. Click a player (or the list) to follow them.
Export as GIF (plays in Discord) or an .avi video next to the clip.

Clips are saved in `.minecraft/sixbell-clips/`, settings in `config/sixbell-clips.json`.

## Building
Push to GitHub and the **build** workflow makes the jar (Actions > build > artifact `sixbell-clips`), or run `gradle build`
with Java 21. Jar: `build/libs/sixbell-clips.jar`.

## Notes
The replay is drawn by the mod itself (wireframe hitboxes over a block-colour copy of the terrain), not the real
textured world. Mobs and item entities are not recorded yet, only players.
