## Ordinary snowball impact regression

Minecraft Java 26.2, Fabric Loader 0.20.1, Fabric API 0.161.1+26.2, Java 25. An isolated server probe exercised the real Snowball onHit method with the mod's cube display active and observed the vanilla broadcast and mod particle emissions.

| Impact | Old vanilla event 3 | Fixed vanilla event 3 | Fixed snowflakes / snow fragments |
| --- | ---: | ---: | ---: |
| Cube strikes a block | 1 | 0 | 33 / 16 |
| Cube strikes a blaze | 1 | 0 | 33 / 16 |
| Unmanaged vanilla snowball strikes a block | 1 | 1 | 0 / 0 |

Both builds still removed projectiles and dealt vanilla snowball damage to the blaze (3 HP). The client assets confirm the invisible air model references the missing-texture sprite for particles. This check covers the server-side event path; no graphical client or integrated-server playthrough was performed.
