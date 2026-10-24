package am.ayb.lsp;

import java.nio.file.Path;
import java.util.Locale;

/** Where Ayb keeps downloaded servers, per-project server workspaces and logs. */
public record AybDirectories(Path cache, Path logs) {

    public static AybDirectories forCurrentUser() {
        Path home = Path.of(System.getProperty("user.home"));
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac")) {
            return new AybDirectories(home.resolve("Library/Caches/ayb"), home.resolve("Library/Logs/ayb"));
        }
        String xdgCache = System.getenv("XDG_CACHE_HOME");
        Path cache = xdgCache != null && !xdgCache.isBlank() ? Path.of(xdgCache).resolve("ayb") : home.resolve(".cache/ayb");
        return new AybDirectories(cache, cache.resolve("logs"));
    }

    public Path servers() {
        return cache.resolve("servers");
    }

    public Path serverWorkspaces() {
        return cache.resolve("workspaces");
    }
}
