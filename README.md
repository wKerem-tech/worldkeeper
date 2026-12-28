<img src="src/main/resources/assets/worldkeeper/icon.png" width="96" align="right" alt="">

# Worldkeeper

Makes a backup of your singleplayer world every time you leave it, and can bring one back as a new world.

![Screenshot](docs/screenshot.png)

## What it does

- Works by itself: leave a world and a zip is written in the background while you do something else.
- Keeps the last 5 backups of each world and removes older ones.
- A **Backups** button on the world list shows them with date and size.
- Restoring never overwrites anything: the backup comes back as a new world next to the old one.
- Checks every zip after writing it, checks free disk space first, and stops at once when you open the world again.
- If you close the game right after leaving, it waits until the backup is finished.

## Settings

`config/worldkeeper/settings.json`:

| Name | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Make backups when you leave a world |
| `keep` | `5` | Backups per world; older ones are deleted |
| `minutesBetween` | `10` | Skip the backup when the last one is younger than this |
| `leaveFreeGigabytes` | `2` | Do not fill the disk beyond this |

The zips are in `backups/worldkeeper/<world folder>` in your game folder. They are ordinary zips: to restore one without the mod, unpack it into `saves`.

## Good to know

- Only for singleplayer worlds. Servers keep their own backups.
- A backup on the same disk does not help when the disk dies. Copy the important ones somewhere else.
- English and Turkish.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 1.21.11.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and the jar from [Releases](https://github.com/wKerem-tech/worldkeeper/releases) in your `mods` folder.

## Build

`./gradlew build` needs Java 25 for Gradle and Java 21 for the mod, and puts the jar in `build/libs`. `./gradlew runClientGameTest` starts the real game and plays through the mod; the same test runs on every push.

## License

[MIT](LICENSE). The code was written with [Claude Code](https://claude.com/claude-code).
