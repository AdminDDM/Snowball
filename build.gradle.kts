plugins { java }
group = "rolano"
version = "1.1.1"
java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }

val legacyHome = providers.gradleProperty("paperLegacyDir").orElse(providers.environmentVariable("PAPER_LEGACY_DIR"))
val modernHome = providers.gradleProperty("paperModernDir").orElse(providers.environmentVariable("PAPER_MODERN_DIR"))
fun paperClasspath(home: Provider<String>, version: String) = files(home.map { "${it}/versions/$version/paper-$version.jar" }) +
    fileTree(home.map { "${it}/libraries" }) { include("**/*.jar") }
val legacyClasspath = paperClasspath(legacyHome, "1.20.1")
val modernClasspath = paperClasspath(modernHome, "1.21.1")
val mainSource = sourceSets.named("main")
val legacy = sourceSets.create("legacy") {
    java.srcDir("src/legacy/java")
    compileClasspath += mainSource.get().output + legacyClasspath
}
val modern = sourceSets.create("modern") {
    java.srcDir("src/modern/java")
    compileClasspath += mainSource.get().output + modernClasspath
}
dependencies { compileOnly(legacyClasspath) }

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
    options.compilerArgs.add("-proc:none")
    doFirst {
        require(legacyHome.isPresent && modernHome.isPresent) {
            "Set -PpaperLegacyDir and -PpaperModernDir to bootstrapped Paper 1.20.1 and 1.21.1 directories."
        }
    }
}
tasks.jar {
    from(legacy.output, modern.output)
    manifest { attributes("Paperweight-Mappings-Namespace" to "mojang") }
    archiveFileName.set("Snowball-1.1.1-Paper-Universal.jar")
}
