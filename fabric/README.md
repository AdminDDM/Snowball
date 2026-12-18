# Snowball for Fabric

A Fabric port of Snowball by **rolano (_OLINT_)** for Minecraft Java **26.2**. The Paper build is separate and unchanged.

## Install

- **Singleplayer:** install Fabric Loader, [Fabric API for 26.2](https://modrinth.com/mod/fabric-api/version/cSTVVyPF), and the Snowball Fabric JAR in the instance's `mods/`.
- **Dedicated server:** install Fabric Loader, Fabric API, and Snowball in the server's `mods/`. Players can join with an unmodded Minecraft 26.2 client. Installing the mod on a client does not add the mechanics on servers that don't run it.
- Java **25**. The verified combination is Fabric Loader **0.20.1** and Fabric API **0.161.1+26.2**.

## Play

- Normal snowballs look like small cubes and knock back players.
- Right-click a snow layer with a snowball, then walk into the new cube to roll it. It picks up snow layers as it grows, sampling two columns once it's wide enough.
- Right-click the cube to carry it. Right-click a suitable block to set it down, or left-click to throw. Larger cubes knock back harder and apply stronger slowness.
- While carrying a cube, right-click another cube to stack it. The top must be no larger than the cube underneath. To unstack, pick up the top cube.
- Right-click the face of a cube with a carrot, a stick, or blackstone to decorate exactly where you click. Decorations stay attached when you move the cube.
- Punch or shoot a grounded cube to shatter it. Snowballs only break themselves on impact with a cube. Large thrown cubes break in water, lava, and bubbles; they are removed in the void.

## Configure

The first world/server start creates `config/snowball.yml`. It includes size, damage, slowness, snow coverage, performance budgets, and feature switches. For dimension filters, use IDs such as `minecraft:overworld`. An empty list enables all dimensions.

`/snowball reload` (alias `/snowroller reload`) requires operator permissions and removes active cubes. Cubes and decorations are deliberately temporary; they don't survive world/server shutdown or chunk unload.

World-border checks, vanilla build permissions and default PvP rules are respected. Snow layer collection calls Fabric's pre-break event. Paper protection plugins do not run on Fabric; check compatibility with your Fabric protection mod before using this on a protected world.

## Build

Run `gradle build` with JDK 25 and Gradle 9.5+ (Loom 1.17). Alternatively use `compile-local.sh` with Java 25, local 26.2 game/dependency JARs, and Fabric API. The QA fixture belongs in an isolated test instance only; it is not part of the end-user JAR.

[Repository](https://github.com/AdminDDM/Snowball) · [License](LICENSE)
