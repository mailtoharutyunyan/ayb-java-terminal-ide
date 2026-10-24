package am.ayb.lsp;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Builds the command line that starts jdtls over stdio. The flags mirror what the
 * official VS Code Java extension passes, minus the ones that only matter for VS Code.
 */
public final class JdtlsCommand {

    private JdtlsCommand() {
    }

    public static List<String> build(Path java, int javaFeatureVersion, Path jdtlsHome, Path configDirectory, Path dataDirectory) {
        List<String> command = new ArrayList<>(List.of(
                java.toString(),
                "-Declipse.application=org.eclipse.jdt.ls.core.id1",
                "-Dosgi.bundles.defaultStartLevel=4",
                "-Declipse.product=org.eclipse.jdt.ls.core.product",
                "-Dosgi.checkConfiguration=true",
                "-Dosgi.sharedConfiguration.area=" + jdtlsHome.resolve(platformConfigName()),
                "-Dosgi.sharedConfiguration.area.readOnly=true",
                "-Dosgi.configuration.cascaded=true",
                "-Dlog.level=WARNING",
                "-Xms100m",
                "-Xmx2G",
                "-XX:+UseParallelGC",
                "-Dsun.zip.disableMemoryMapping=true",
                "-DDetectVMInstallationsJob.disabled=true",
                // Keep Eclipse's .project/.classpath/.settings out of the user's project; jdtls reads
                // this as a system property at startup (the VS Code extension passes it the same way).
                "-Djava.import.generatesMetadataFilesAtProjectRoot=false"));
        if (javaFeatureVersion >= 24) {
            // Newer JDKs cap XML entity sizes, which breaks reading large Maven POMs.
            command.add("-Djdk.xml.maxGeneralEntitySizeLimit=0");
            command.add("-Djdk.xml.totalEntitySizeLimit=0");
        }
        command.addAll(List.of(
                "--add-modules=ALL-SYSTEM",
                "--add-opens", "java.base/java.util=ALL-UNNAMED",
                "--add-opens", "java.base/java.lang=ALL-UNNAMED",
                "--add-opens", "java.base/sun.nio.fs=ALL-UNNAMED",
                "-jar", findLauncherJar(jdtlsHome).toString(),
                "-configuration", configDirectory.toString(),
                "-data", dataDirectory.toString()));
        return command;
    }

    /** One jdtls workspace per project root, so indexes never mix between projects. */
    public static Path dataDirectoryFor(Path projectRoot, Path workspacesDirectory) {
        String absolute = projectRoot.toAbsolutePath().normalize().toString();
        String name = projectRoot.getFileName() == null ? "root" : projectRoot.getFileName().toString();
        return workspacesDirectory.resolve(name + "-" + sha1(absolute).substring(0, 12));
    }

    static String platformConfigName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        boolean arm = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT).contains("aarch64");
        if (os.contains("mac")) {
            return arm ? "config_mac_arm" : "config_mac";
        }
        if (os.contains("win")) {
            return "config_win";
        }
        return arm ? "config_linux_arm" : "config_linux";
    }

    static Path findLauncherJar(Path jdtlsHome) {
        try (Stream<Path> plugins = Files.list(jdtlsHome.resolve("plugins"))) {
            return plugins
                    .filter(p -> p.getFileName().toString().matches("org\\.eclipse\\.equinox\\.launcher_.*\\.jar"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No equinox launcher jar in " + jdtlsHome.resolve("plugins")));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read jdtls plugins in " + jdtlsHome, e);
        }
    }

    private static String sha1(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is required by every Java runtime", e);
        }
    }
}
