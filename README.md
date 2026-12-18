<img align="right" src="src/main/resources/icon.png" width="64" alt="Snowball icon">

# Snowball

Snowball turns Minecraft snowball fights into something you can build with. Roll snow into larger cubes, carry and throw them, or stack and decorate them to make snowmen.

[Русский README](README.ru.md)

## Installation and compatibility

Both builds target **Minecraft Java 26.2** and require **Java 25**. Install only the build for your platform.

| Platform | Where to install | Download |
| --- | --- | --- |
| Paper (tested on build 135) | Server `plugins/` folder | [Paper 1.1.0](dist/Snowball-1.1.0-Paper-26.2.jar) |
| Fabric | Client `mods/` for singleplayer, or server `mods/` for multiplayer | [Fabric 1.1.0-fabric.1](dist/Snowball-1.1.0-Fabric-26.2.jar) |

- **Paper:** no client mod or resource pack is required.
- **Fabric:** install [Fabric API for 26.2](https://modrinth.com/mod/fabric-api/version/cSTVVyPF) in the same `mods/` folder. A Fabric server with Snowball accepts vanilla 26.2 clients. A client-only installation adds the mechanics to singleplayer, not to servers without Snowball. See the [Fabric guide](fabric/README.md) and [test results](fabric/QA/BUILD-VERIFIED.md).
- [SHA-256 checksums](dist/SHA256SUMS.txt)

**Upgrading the Paper plugin from SnowRoller?** Stop the server and replace the old JAR. Keep `plugins/SnowRoller/`: Snowball copies its settings on first start if `plugins/Snowball/config.yml` doesn't already exist, without changing the original file.

## How to play

| Action | What happens |
| --- | --- |
| Throw a regular snowball | A small snow cube flies through the air and knocks back a player on hit. |
| Right-click a snow layer with a snowball | Place a snow cube on the ground. Walk into it to roll it, including diagonally. It collects layers and grows; wider cubes can gather snow from two adjacent blocks at a time. |
| Right-click a cube, then right-click the ground | Pick the cube up overhead and put it back down. Players can handle each other's cubes. |
| Left-click while carrying a cube | Throw it. Larger cubes knock back harder and slow targets more. By default, a hit deals half a heart before armor and applies slowness for three seconds. |
| Right-click another cube while carrying one | Stack the carried cube on top. Only the top cube can be picked up. |
| Right-click with a carrot, a stick, or blackstone | Place a decoration where you click. Sticks keep the tilt from your look angle. Decorations move with the cube and do not drop when it shatters. |

Successful right-click actions also play the vanilla hand swing. Punches and non-snowball projectiles can shatter resting cubes; a snowball that hits a resting cube breaks without destroying it. Large cubes can leave a patch of snow that's deepest at the center. Thrown cubes shatter in water, lava, and bubble columns, and are removed below the world's lower bound.

## Gameplay previews

| Snowball fights | Rolling a snowball |
| --- | --- |
| ![Small snowballs knock back another player on hit.](docs/media/throwingsnowballs.gif) | ![Place a snowball on a snow layer and push it to gather more snow.](docs/media/bigsnowball.gif) |

| Throwing a large snowball | Decorating a snowman |
| --- | --- |
| ![Pick up a large snowball and throw it to knock back and slow your target.](docs/media/throwingbigsnowball.gif) | ![Decorate stacked snowballs with carrots, sticks, and blackstone.](docs/media/snowmanbuild.gif) |

## Paper server settings

For Fabric, see [its configuration guide](fabric/README.md#configure).

Paper creates `plugins/Snowball/config.yml` on first launch. See the [default config](src/main/resources/config.yml) for switches, growth, stack and decoration limits, damage, knockback, duration, and snow coverage. The default stack limit is three cubes.

- `/snowball reload` rereads the config and clears active cubes. `/snowroller reload` still works as an alias.
- `snowroller.use` is enabled for players by default. `snowroller.reload` is granted to operators by default; the permission names were kept for upgrades.
- The plugin limits the number of active and in-flight cubes and budgets snow coverage and effects per tick. Player impacts respect the world's PvP setting by default. Test compatibility with your server's protection plugins before enabling terrain changes.
- Cubes and decorations are temporary. They do not survive chunk unloads or server restarts.

## Build from source

Fabric is a separate Gradle project in [`fabric/`](fabric/README.md#build). The instructions below are for Paper.

Use JDK 25 and a bootstrapped Paper 26.2 build 135 directory. The plugin uses Paper's native collision code for projectiles.

```sh
gradle -PpaperDir=/path/to/paper build
```

See [the verification notes](QA/TESTED-1.1.0.md) and [the local build script](compile-local.sh).

By **rolano (_OLINT_)**. [Paper license](LICENSE) · [Fabric license](fabric/LICENSE).
