package am.ayb.core.lang;

import am.ayb.core.text.TextPosition;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Code intelligence for one project. The UI talks only to this interface; the jdtls
 * implementation lives in the {@code ayb-lsp} module.
 *
 * <p>Listeners are called on a background thread. Implementations must be safe to call
 * from any thread.
 */
public interface LanguageService extends AutoCloseable {

    void start();

    void opened(Path file, String text);

    void changed(Path file, String text);

    void saved(Path file);

    void closed(Path file);

    CompletableFuture<List<CompletionItem>> complete(Path file, TextPosition position);

    CompletableFuture<List<Location>> definition(Path file, TextPosition position);

    CompletableFuture<List<Symbol>> workspaceSymbols(String query);

    /** The structure of one file: its classes and their members, nested. */
    CompletableFuture<List<OutlineNode>> outline(Path file);

    void onDiagnostics(DiagnosticsListener listener);

    void onStatus(StatusListener listener);

    @Override
    void close();

    @FunctionalInterface
    interface DiagnosticsListener {
        void diagnosticsChanged(Path file, List<Diagnostic> diagnostics);
    }

    @FunctionalInterface
    interface StatusListener {
        void statusChanged(ServerStatus status);
    }
}
