# Verified build
- Minecraft Java Edition 26.2, Java 25, Fabric Loader 0.20.1, Fabric API 0.161.1+26.2.
- Same JAR on the dedicated server and singleplayer: SHA-256 `4585c0556f367bd8c7faac6f399fed377a294153d6439b121a902d6011994428`.
- Dedicated test used a connected vanilla client; singleplayer test used the integrated server. Both used the isolated QA fixture through vanilla server packet handlers.
- See dedicated.txt and singleplayer.txt for scenario evidence. This is not a high-player-count benchmark or a test of third-party protection mods.
- Native Java sources compiled against both the client and the dedicated server game JAR. The shipped JAR was built with compile-local.sh.
