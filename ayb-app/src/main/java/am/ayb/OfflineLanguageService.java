package am.ayb;

import am.ayb.core.lang.CompletionItem;
import am.ayb.core.lang.LanguageService;
import am.ayb.core.lang.Location;
import am.ayb.core.lang.OutlineNode;
import am.ayb.core.lang.ServerStatus;
import am.ayb.core.lang.Symbol;
import am.ayb.core.text.TextPosition;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Used with {@code --no-java-server}: editing works, code intelligence is simply absent. */
final class OfflineLanguageService implements LanguageService {

    @Override
    public void start() {
    }

    @Override
    public void opened(Path file, String text) {
    }

    @Override
    public void changed(Path file, String text) {
    }

    @Override
    public void saved(Path file) {
    }

    @Override
    public void closed(Path file) {
    }

    @Override
    public CompletableFuture<List<CompletionItem>> complete(Path file, TextPosition position) {
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public CompletableFuture<List<Location>> definition(Path file, TextPosition position) {
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public CompletableFuture<List<Symbol>> workspaceSymbols(String query) {
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public CompletableFuture<List<OutlineNode>> outline(Path file) {
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public CompletableFuture<am.ayb.core.lang.RunTarget> prepareRun(Path file) {
        return CompletableFuture.failedFuture(new IllegalStateException("Running needs the Java server; start Ayb without --no-java-server."));
    }

    @Override
    public void onDiagnostics(DiagnosticsListener listener) {
    }

    @Override
    public void onStatus(StatusListener listener) {
        listener.statusChanged(ServerStatus.of(ServerStatus.State.STOPPED, ""));
    }

    @Override
    public void close() {
    }
}
