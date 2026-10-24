package am.ayb.lsp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Downloads jdtls on first use and unpacks it into the Ayb cache. The archive is checked
 * against the SHA-256 that Eclipse publishes before anything is unpacked.
 */
public final class JdtlsInstaller {

    private static final String INSTALLED_MARKER = ".installed";

    private final JdtlsDistribution distribution;
    private final Path serversDirectory;
    private final HttpClient http;

    public JdtlsInstaller(JdtlsDistribution distribution, Path serversDirectory) {
        this.distribution = distribution;
        this.serversDirectory = serversDirectory;
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20))
                .build();
    }

    /** Returns the jdtls home directory, downloading and unpacking it if needed. */
    public Path ensureInstalled(Consumer<String> progress) {
        Path home = serversDirectory.resolve(distribution.directoryName());
        if (isInstalled(home)) {
            return home;
        }
        try {
            Files.createDirectories(serversDirectory);
            Path archive = Files.createTempFile(serversDirectory, "jdtls-", ".tar.gz");
            Path staging = Files.createTempDirectory(serversDirectory, "jdtls-unpack-");
            try {
                progress.accept("Downloading jdtls " + distribution.version());
                download(archive, progress);
                progress.accept("Unpacking jdtls " + distribution.version());
                unpack(archive, staging);
                Files.writeString(staging.resolve(INSTALLED_MARKER), distribution.sha256());
                deleteRecursively(home);
                Files.move(staging, home, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(archive);
                deleteRecursively(staging);
            }
            return home;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not install jdtls " + distribution.version(), e);
        }
    }

    boolean isInstalled(Path home) {
        Path marker = home.resolve(INSTALLED_MARKER);
        try {
            return Files.isRegularFile(marker) && Files.readString(marker).trim().equals(distribution.sha256());
        } catch (IOException e) {
            return false;
        }
    }

    private void download(Path target, Consumer<String> progress) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(distribution.downloadUri()).timeout(Duration.ofMinutes(10)).GET().build();
        HttpResponse<InputStream> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Download interrupted", e);
        }
        if (response.statusCode() != 200) {
            throw new IOException("Download failed with HTTP " + response.statusCode() + " for " + distribution.downloadUri());
        }

        MessageDigest sha256 = newSha256();
        long total = response.headers().firstValueAsLong("Content-Length").orElse(-1);
        try (InputStream in = response.body();
             OutputStream out = new DigestOutputStream(Files.newOutputStream(target), sha256)) {
            byte[] chunk = new byte[64 * 1024];
            long received = 0;
            int lastReportedPercent = -1;
            for (int read; (read = in.read(chunk)) != -1; ) {
                out.write(chunk, 0, read);
                received += read;
                if (total > 0) {
                    int percent = (int) (received * 100 / total);
                    if (percent / 10 != lastReportedPercent / 10) {
                        lastReportedPercent = percent;
                        progress.accept("Downloading jdtls " + distribution.version() + " · " + percent + "%");
                    }
                }
            }
        }

        String actual = HexFormat.of().formatHex(sha256.digest());
        if (!actual.equalsIgnoreCase(distribution.sha256())) {
            throw new IOException("jdtls archive checksum mismatch: expected " + distribution.sha256() + ", got " + actual);
        }
    }

    // Java has no tar reader in the JDK; every supported OS (macOS, Linux, Windows 10+) ships bsdtar or GNU tar.
    private static void unpack(Path archive, Path directory) throws IOException {
        Process tar = new ProcessBuilder("tar", "-xzf", archive.toString(), "-C", directory.toString())
                .redirectErrorStream(true)
                .start();
        String output = new String(tar.getInputStream().readAllBytes());
        try {
            if (!tar.waitFor(5, TimeUnit.MINUTES)) {
                tar.destroyForcibly();
                throw new IOException("Unpacking jdtls timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Unpacking interrupted", e);
        }
        if (tar.exitValue() != 0) {
            throw new IOException("tar failed with exit code " + tar.exitValue() + ": " + output.strip());
        }
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }

    private static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
