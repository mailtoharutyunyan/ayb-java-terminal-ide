package am.ayb.tui;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Copy and paste through the system clipboard. On macOS that is {@code pbcopy}/{@code pbpaste};
 * elsewhere, or if those fail, the text stays inside Ayb.
 */
final class Clipboard {

    private static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

    private String fallback = "";

    void copy(String text) {
        fallback = text;
        if (!MAC) {
            return;
        }
        try {
            Process process = new ProcessBuilder("pbcopy").start();
            try (OutputStream in = process.getOutputStream()) {
                in.write(text.getBytes(StandardCharsets.UTF_8));
            }
            process.waitFor(2, TimeUnit.SECONDS);
        } catch (IOException e) {
            // Keep the in-app copy; the system clipboard is a convenience.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    String paste() {
        if (!MAC) {
            return fallback;
        }
        try {
            Process process = new ProcessBuilder("pbpaste").redirectErrorStream(true).start();
            String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return process.waitFor(2, TimeUnit.SECONDS) && process.exitValue() == 0 ? text : fallback;
        } catch (IOException e) {
            return fallback;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallback;
        }
    }
}
