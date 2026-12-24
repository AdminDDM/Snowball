# Snowball 1.1.1 — Universal Paper verification

Test date: 2026-12-24.

**Artifact:** `Snowball-1.1.1-Paper-Universal.jar` (one identical JAR for all rows)  
**SHA-256:** `2cba4b3e770b596b8d706579c31dc084d4533b0e5781e99f07fc530675024522`

## Tested server builds

| Minecraft | Paper build | Java runtime | Gameplay assertions |
| --- | --- | --- | --- |
| 1.20.1 | 196 (stable) | 17 | 50 passed |
| 1.20.5 | 22 (alpha) | 21 | 45 passed |
| 1.20.6 | 151 (stable) | 21 | 45 passed |
| 1.21 | 130 (stable) | 21 | 45 passed |
| 1.21.1 | 133 (stable) | 21 | 45 passed |
| 1.21.3 | 83 (stable) | 21 | 45 passed |
| 1.21.4 | 232 (stable) | 21 | 45 passed |
| 1.21.5 | 114 (alpha) | 21 | 45 passed |
| 1.21.6 | 48 (stable) | 21 | 45 passed |
| 1.21.7 | 32 (stable) | 21 | 45 passed |
| 1.21.8 | 60 (stable) | 21 | 45 passed |
| 1.21.9 | 59 (alpha) | 21 | 45 passed |
| 1.21.10 | 130 (stable) | 21 | 45 passed |
| 1.21.11 | 133 (stable) | 21 | 45 passed |
| 26.1.1 | 29 (alpha) | 25 | 45 passed |
| 26.1.2 | 74 (stable) | 25 | 45 passed |
| 26.2 | 135 (stable) | 25 | 45 passed |
| 26.3 | 278 (stable) | 25 | 45 passed |
| 26.4 | 71 (alpha) | 25 | 45 passed |
| 26.4.1 | 88 (beta) | 25 | 50 passed |

Paper's official downloads service has 26.1.1 and 26.1.2 but no 26.1 release. 1.20.2/1.20.4 and versions not in the table are not verified. The alpha/beta rows describe the actual experimental Paper builds tested, not a recommendation to deploy those builds in production.

## Changes

- Shared Java 17 gameplay classes. A legacy 1.20.1 Spigot-mapped native adapter and a Mojang-mapped 1.20.5+ adapter preserve the native interaction entity projectile collision and exact water/lava ray tracing. The same JAR selects the bridge at startup.
- Older Paper versions dispatch precise entity clicks through their own HandlerList. Register that route when separate, so decorations still work; register it only once when newer Paper shares the list. This was a real compatibility issue found and fixed by testing.
- Compatible particle and slowness registry names; 1.20.1 has no Display teleport-duration field or Bukkit DamageSource, so use its supported APIs while preserving one-tick transformation interpolation and the cancellable damage event.
- No changes to the default configuration, gameplay balance, artwork, permissions, Fabric build or earlier JARs.

## Gameplay verification

Using two independent real connected loopback protocol clients and an actual Paper server on every row, the QA fixture dispatched the real registered Bukkit events, moved the players on the server and launched native snowballs and arrows. **910 passing assertions** across 20 releases (45 per release, 50 on 1.20.1 and 26.4.1), including:

- creation and single survival-item consumption; actual BlockDisplay transformation, native interaction width/height and nonpersistent entities;
- pushing, growth and snow-layer consumption; pickup overhead, responsive collider switching, putdown and stacking, top-only pickup;
- carrot, tilted stick and blackstone decoration types, item cost and cleanup;
- actual carried-cube throw, configured damage and slowness; native small snowball collision with resting cube without destroying it; arrow shattering and decoration cleanup;
- normal native snowball player hit, plugin knockback and hidden original projectile;
- native water, lava and bubble-column shape tracing; air ignored; wall collision, graduated snow coverage, reload and zero orphan displays;
- additional actual liquid impact with no snow cover, no knockback while PvP disabled, and a canceled projectile damage probe on both oldest and newest endpoints.

Both protocol clients received actual entity-spawn, entity metadata, movement, particle and sound packets. Original migration and stick orientation tests also passed. Some first attempts failed due to the independent test harness (old login packet names, fixture teleport distance, natural regeneration) and Java 25 native server crash on 1.21; the final runs used the recommended Java versions and the corrected fixture. The separate handler-list defect in the plugin was fixed and fully retested.

## Visual QA

All **20 versions** were also run with their own genuine vanilla graphical Minecraft clients connected to the matching Paper server. A spectator saw the real BlockDisplay/ItemDisplay models while the test actor performed the gameplay events. OpenGL (Mesa software rendering) and the newer Vulkan renderer (Mesa llvmpipe with the client's documented-in-code CPU-device switch) were used as appropriate.

- 96 unretouched in-game screenshots: four consistent views on every version (ground cube, decorated three-tier snowman, carrying, ordinary small projectile), plus 16 rotating decorated-cube flight frames.
- All screenshots were visually compared. Cube dimensions, stack alignment, carrot orientation, blackstone and stick placement, overhead carry and the small snow-cube projectile were consistent. The rotating thrown decoration stayed attached. No missing/duplicate models, displaced decorations, or other visible regressions were found in the inspected frames.
- As a supplemental comparison, the shaded snow-pixel mask in a fixed snowman crop had at least **99.5684% intersection-over-union** relative to the 1.21.1 capture, across all 20 clients. In the overhead-carry crop, the lowest overlap was 96.9462% due in part to the vanilla nameplate/lighting difference. These are comparison metrics, not promises of pixel-identical rendering. The complete raw captures and CSV are in the QA archive.
- Client first-launch warnings and spectator/HUD/cloud differences are vanilla. Initial graphic harness attempts required a retry for an unfinished frame on 1.20.1 and enabling the software Vulkan CPU device on 26.4.1; the final screenshots came from successful live gameplay on the official clients. No release code was changed after the server matrix passed.

## Reproduction and limits

See [QA fixtures](universal/README.md). Local offline loopback only, official Paper builds. The vanilla graphical clients used a software renderer; physical GPU/shader packs, online authentication, real third-party protection plugins and arbitrary modpacks were not tested. No music or audio was needed to inspect rendering. The client itself never required this plugin or a resource pack.

The documented local build script was executed with JDK 25; all class and resource bytes matched the delivered JAR exactly. The Gradle configuration is supplied for the same bootstrapped server inputs; Gradle was not used to produce the verified binary. 
