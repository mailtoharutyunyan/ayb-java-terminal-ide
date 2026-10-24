package am.ayb.lsp;

import am.ayb.core.lang.ServerStatus;
import com.google.gson.JsonObject;
import org.eclipse.lsp4j.ConfigurationParams;
import org.eclipse.lsp4j.MessageActionItem;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.ProgressParams;
import org.eclipse.lsp4j.PublishDiagnosticsParams;
import org.eclipse.lsp4j.RegistrationParams;
import org.eclipse.lsp4j.ShowMessageRequestParams;
import org.eclipse.lsp4j.UnregistrationParams;
import org.eclipse.lsp4j.WorkDoneProgressCreateParams;
import org.eclipse.lsp4j.WorkspaceFolder;
import org.eclipse.lsp4j.jsonrpc.services.JsonNotification;
import org.eclipse.lsp4j.services.LanguageClient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Receives what jdtls pushes to us: diagnostics, log lines and its own
 * {@code language/status} and {@code language/progressReport} notifications.
 */
final class AybLanguageClient implements LanguageClient {

    private static final System.Logger LOG = System.getLogger(AybLanguageClient.class.getName());

    private final Consumer<PublishDiagnosticsParams> diagnostics;
    private final Consumer<ServerStatus> status;
    private final List<WorkspaceFolder> workspaceFolders;
    private volatile boolean ready;

    AybLanguageClient(Consumer<PublishDiagnosticsParams> diagnostics, Consumer<ServerStatus> status, List<WorkspaceFolder> workspaceFolders) {
        this.diagnostics = diagnostics;
        this.status = status;
        this.workspaceFolders = workspaceFolders;
    }

    @Override
    public void publishDiagnostics(PublishDiagnosticsParams params) {
        diagnostics.accept(params);
    }

    @JsonNotification("language/status")
    public void languageStatus(JsonObject params) {
        String type = text(params, "type");
        String message = text(params, "message");
        switch (type) {
            case "Starting", "Message" -> {
                if (!ready) {
                    status.accept(ServerStatus.of(ServerStatus.State.IMPORTING, message));
                }
            }
            case "ServiceReady", "Started" -> {
                ready = true;
                status.accept(ServerStatus.of(ServerStatus.State.READY, "Java ready"));
            }
            case "Error" -> status.accept(ServerStatus.of(ServerStatus.State.ERROR, message));
            default -> LOG.log(System.Logger.Level.DEBUG, "jdtls status {0}: {1}", type, message);
        }
    }

    @JsonNotification("language/progressReport")
    public void progressReport(JsonObject params) {
        boolean complete = params.has("complete") && params.get("complete").getAsBoolean();
        if (ready || complete) {
            return;
        }
        String task = text(params, "task");
        String detail = text(params, "status");
        status.accept(ServerStatus.of(ServerStatus.State.IMPORTING, detail.isEmpty() ? task : task + " · " + detail));
    }

    @JsonNotification("language/actionableNotification")
    public void actionableNotification(JsonObject params) {
        LOG.log(System.Logger.Level.INFO, "jdtls: {0}", text(params, "message"));
    }

    @JsonNotification("language/eventNotification")
    public void eventNotification(JsonObject params) {
        LOG.log(System.Logger.Level.DEBUG, "jdtls event: {0}", params);
    }

    @Override
    public void logMessage(MessageParams message) {
        LOG.log(System.Logger.Level.DEBUG, "jdtls {0}: {1}", message.getType(), message.getMessage());
    }

    @Override
    public void showMessage(MessageParams message) {
        LOG.log(System.Logger.Level.INFO, "jdtls {0}: {1}", message.getType(), message.getMessage());
    }

    @Override
    public CompletableFuture<MessageActionItem> showMessageRequest(ShowMessageRequestParams request) {
        LOG.log(System.Logger.Level.INFO, "jdtls asked: {0}", request.getMessage());
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void telemetryEvent(Object object) {
        // jdtls sends build statistics here; Ayb does not collect telemetry.
    }

    @Override
    public CompletableFuture<List<Object>> configuration(ConfigurationParams params) {
        // Settings are sent once in initializationOptions; jdtls treats null as "use defaults".
        List<Object> answers = new ArrayList<>();
        params.getItems().forEach(item -> answers.add(null));
        return CompletableFuture.completedFuture(answers);
    }

    @Override
    public CompletableFuture<List<WorkspaceFolder>> workspaceFolders() {
        return CompletableFuture.completedFuture(workspaceFolders);
    }

    @Override
    public CompletableFuture<Void> registerCapability(RegistrationParams params) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> unregisterCapability(UnregistrationParams params) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> createProgress(WorkDoneProgressCreateParams params) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void notifyProgress(ProgressParams params) {
        // jdtls reports the same work through language/progressReport, which carries readable task names.
    }

    private static String text(JsonObject json, String member) {
        return json.has(member) && !json.get(member).isJsonNull() ? json.get(member).getAsString() : "";
    }
}
