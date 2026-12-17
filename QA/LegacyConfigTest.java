package rolano.snowroller;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

final class LegacyConfigTest {
    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("snowball-config-test");
        try {
            Path oldDir = Files.createDirectory(tmp.resolve("SnowRoller"));
            Path oldFile = oldDir.resolve("config.yml");
            Path newDir = tmp.resolve("Snowball");
            check(!LegacyConfig.importIfNeeded(newDir));
            String sample = "# Previously tuned\nenabled: false\nrolling:\n  initial-size: 1.4\n";
            Files.writeString(oldFile, sample);
            check(LegacyConfig.importIfNeeded(newDir));
            Path result = newDir.resolve("config.yml");
            check(Files.readString(result).startsWith("# Snowball\n# Author: rolano (_OLINT_)\n# Repository: https://github.com/AdminDDM/Snowball\n"));
            check(Files.readString(result).endsWith(sample));
            check(Files.readString(oldFile).equals(sample));
            Files.writeString(result, "enabled: true\n");
            check(!LegacyConfig.importIfNeeded(newDir));
            check(Files.readString(result).equals("enabled: true\n"));
            System.out.println("PASS: new install fallback, legacy migration, original and existing config preserved");
        } finally {
            try (var paths = Files.walk(tmp)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError("config migration regression");
    }
}
