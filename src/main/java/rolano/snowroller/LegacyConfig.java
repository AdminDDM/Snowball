package rolano.snowroller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

final class LegacyConfig {
    private static final String HEADER = """
        # Snowball
        # Author: rolano (_OLINT_)
        # Repository: https://github.com/AdminDDM/Snowball

        """;

    private LegacyConfig() {}

    static boolean importIfNeeded(Path dataFolder) throws IOException {
        Path config = dataFolder.resolve("config.yml");
        Path legacy = dataFolder.resolveSibling("SnowRoller").resolve("config.yml");
        if (Files.exists(config) || !Files.isRegularFile(legacy)) return false;

        String previous = Files.readString(legacy);
        if (previous.startsWith("\uFEFF")) previous = previous.substring(1);
        Files.createDirectories(dataFolder);
        Path temporary = Files.createTempFile(dataFolder, "config-import-", ".tmp");
        try {
            Files.writeString(temporary, HEADER + previous);
            Files.move(temporary, config); // Never replace an existing config.
        } finally {
            Files.deleteIfExists(temporary);
        }
        return true;
    }
}
