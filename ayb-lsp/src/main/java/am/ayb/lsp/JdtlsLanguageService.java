package am.ayb.lsp;

import am.ayb.core.lang.CompletionItem;
import am.ayb.core.lang.Diagnostic;
import am.ayb.core.lang.LanguageService;
import am.ayb.core.lang.Location;
import am.ayb.core.lang.OutlineNode;
import am.ayb.core.lang.RunTarget;
import am.ayb.core.lang.ServerStatus;
import am.ayb.core.lang.Symbol;
import am.ayb.core.text.TextPosition;
import org.eclipse.lsp4j.ClientCapabilities;
import org.eclipse.lsp4j.ClientInfo;
import org.eclipse.lsp4j.CompletionCapabilities;
import org.eclipse.lsp4j.CompletionItemCapabilities;
import org.eclipse.lsp4j.CompletionParams;
import org.eclipse.lsp4j.DefinitionCapabilities;
import org.eclipse.lsp4j.DefinitionParams;
import org.eclipse.lsp4j.DidChangeTextDocumentParams;
import org.eclipse.lsp4j.DidCloseTextDocumentParams;
import org.eclipse.lsp4j.DidOpenTextDocumentParams;
import org.eclipse.lsp4j.DidSaveTextDocumentParams;
import org.eclipse.lsp4j.DocumentSymbol;
import org.eclipse.lsp4j.DocumentSymbolCapabilities;
import org.eclipse.lsp4j.DocumentSymbolParams;
import org.eclipse.lsp4j.ExecuteCommandParams;
import org.eclipse.lsp4j.InitializeParams;
import org.eclipse.lsp4j.InitializedParams;
import org.eclipse.lsp4j.PublishDiagnosticsCapabilities;
import org.eclipse.lsp4j.PublishDiagnosticsParams;
import org.eclipse.lsp4j.SymbolCapabilities;
import org.eclipse.lsp4j.SynchronizationCapabilities;
import org.eclipse.lsp4j.TextDocumentClientCapabilities;
import org.eclipse.lsp4j.TextDocumentContentChangeEvent;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.eclipse.lsp4j.TextDocumentItem;
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier;
import org.eclipse.lsp4j.WindowClientCapabilities;
import org.eclipse.lsp4j.WorkspaceClientCapabilities;
import org.eclipse.lsp4j.WorkspaceFolder;
import org.eclipse.lsp4j.WorkspaceSymbolParams;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.eclipse.lsp4j.jsonrpc.Launcher;
import org.eclipse.lsp4j.services.LanguageServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * {@link LanguageService} backed by a jdtls process for one project.
 *
 * <p>Files opened before the server is up are remembered and handed over as soon as it
 * finishes initializing, so the UI never has to wait for jdtls.
 */
public final class JdtlsLanguageService implements LanguageService {

    private static final System.Logger LOG = System.getLogger(JdtlsLanguageService.class.getName());
    private static final int MAX_COMPLETIONS = 200;

    private final Path projectRoot;
    private final AybDirectories directories;
    private final JdtlsDistribution distribution;
    private final List<DiagnosticsListener> diagnosticsListeners = new CopyOnWriteArrayList<>();
    private final List<StatusListener> statusListeners = new CopyOnWriteArrayList<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    private final Object lock = new Object();
    private final Map<String, OpenDocument> openDocuments = new LinkedHashMap<>();
    private JdtlsServer server;
    private Process process;
    private volatile ServerStatus status = ServerStatus.of(ServerStatus.State.STOPPED, "");

    private record OpenDocument(String uri, int version, String text) {
    }

    public JdtlsLanguageService(Path projectRoot, AybDirectories directories, JdtlsDistribution distribution) {
        this.projectRoot = projectRoot.toAbsolutePath().normalize();
        this.directories = directories;
        this.distribution = distribution;
    }

    @Override
    public void start() {
        executor.execute(() -> {
            try {
                launch();
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR, "jdtls failed to start", e);
                publishStatus(ServerStatus.of(ServerStatus.State.ERROR, "Java server failed: " + e.getMessage()));
            }
        });
    }

    private void launch() {
        publishStatus(ServerStatus.of(ServerStatus.State.STARTING, "Starting Java server"));
        Path home = new JdtlsInstaller(distribution, directories.servers())
                .ensureInstalled(message -> publishStatus(ServerStatus.of(ServerStatus.State.STARTING, message)));

        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path configDirectory = directories.servers().resolve(distribution.directoryName() + "-config");
        Path dataDirectory = JdtlsCommand.dataDirectoryFor(projectRoot, directories.serverWorkspaces());
        List<String> command = JdtlsCommand.build(java, Runtime.version().feature(), home, configDirectory, dataDirectory);

        Process started;
        try {
            Files.createDirectories(directories.logs());
            started = new ProcessBuilder(command)
                    .directory(projectRoot.toFile())
                    .redirectError(ProcessBuilder.Redirect.appendTo(directories.logs().resolve("jdtls.log").toFile()))
                    .start();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not start jdtls", e);
        }

        String rootUri = LspConversions.uri(projectRoot);
        List<WorkspaceFolder> folders = List.of(new WorkspaceFolder(rootUri, projectRoot.getFileName().toString()));
        AybLanguageClient client = new AybLanguageClient(this::publishDiagnostics, this::publishStatus, folders);
        Launcher<JdtlsServer> launcher = new Launcher.Builder<JdtlsServer>()
                .setLocalService(client)
                .setRemoteInterface(JdtlsServer.class)
                .setInput(started.getInputStream())
                .setOutput(started.getOutputStream())
                .setExecutorService(executor)
                .create();
        launcher.startListening();
        JdtlsServer remote = launcher.getRemoteProxy();

        publishStatus(ServerStatus.of(ServerStatus.State.IMPORTING, "Importing " + projectRoot.getFileName()));
        remote.initialize(initializeParams(rootUri, folders)).join();
        remote.initialized(new InitializedParams());

        synchronized (lock) {
            process = started;
            server = remote;
            for (OpenDocument document : openDocuments.values()) {
                remote.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(
                        new TextDocumentItem(document.uri(), "java", document.version(), document.text())));
            }
        }
        started.onExit().thenRun(() -> {
            if (status.state() != ServerStatus.State.STOPPED) {
                publishStatus(ServerStatus.of(ServerStatus.State.ERROR, "Java server stopped (exit " + started.exitValue() + ")"));
            }
        });
    }

    private InitializeParams initializeParams(String rootUri, List<WorkspaceFolder> folders) {
        TextDocumentClientCapabilities text = new TextDocumentClientCapabilities();
        text.setSynchronization(new SynchronizationCapabilities(false, false, true));
        text.setCompletion(new CompletionCapabilities(new CompletionItemCapabilities(false)));
        text.setDefinition(new DefinitionCapabilities());
        text.setPublishDiagnostics(new PublishDiagnosticsCapabilities());
        DocumentSymbolCapabilities symbols = new DocumentSymbolCapabilities();
        symbols.setHierarchicalDocumentSymbolSupport(true);
        text.setDocumentSymbol(symbols);

        WorkspaceClientCapabilities workspace = new WorkspaceClientCapabilities();
        workspace.setConfiguration(true);
        workspace.setWorkspaceFolders(true);
        workspace.setSymbol(new SymbolCapabilities());

        WindowClientCapabilities window = new WindowClientCapabilities();
        window.setWorkDoneProgress(true);

        ClientCapabilities capabilities = new ClientCapabilities();
        capabilities.setTextDocument(text);
        capabilities.setWorkspace(workspace);
        capabilities.setWindow(window);

        InitializeParams params = new InitializeParams();
        params.setProcessId((int) ProcessHandle.current().pid());
        params.setClientInfo(new ClientInfo("ayb", "0.1.0"));
        params.setRootUri(rootUri);
        params.setWorkspaceFolders(folders);
        params.setCapabilities(capabilities);
        params.setInitializationOptions(Map.of(
                "bundles", List.of(),
                "workspaceFolders", List.of(rootUri),
                "settings", Map.of("java", Map.of("import", Map.of("generatesMetadataFilesAtProjectRoot", false))),
                "extendedClientCapabilities", Map.of(
                        "progressReportProvider", true,
                        "classFileContentsSupport", true)));
        return params;
    }

    @Override
    public void opened(Path file, String text) {
        if (!isJava(file)) {
            return;
        }
        String uri = LspConversions.uri(file);
        synchronized (lock) {
            OpenDocument document = new OpenDocument(uri, 1, text);
            openDocuments.put(uri, document);
            if (server != null) {
                server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "java", 1, text)));
            }
        }
    }

    @Override
    public void changed(Path file, String text) {
        if (!isJava(file)) {
            return;
        }
        String uri = LspConversions.uri(file);
        synchronized (lock) {
            OpenDocument previous = openDocuments.get(uri);
            int version = previous == null ? 1 : previous.version() + 1;
            openDocuments.put(uri, new OpenDocument(uri, version, text));
            if (server != null) {
                server.getTextDocumentService().didChange(new DidChangeTextDocumentParams(
                        new VersionedTextDocumentIdentifier(uri, version),
                        List.of(new TextDocumentContentChangeEvent(text))));
            }
        }
    }

    @Override
    public void saved(Path file) {
        if (!isJava(file)) {
            return;
        }
        synchronized (lock) {
            if (server != null) {
                server.getTextDocumentService().didSave(new DidSaveTextDocumentParams(new TextDocumentIdentifier(LspConversions.uri(file))));
            }
        }
    }

    @Override
    public void closed(Path file) {
        if (!isJava(file)) {
            return;
        }
        String uri = LspConversions.uri(file);
        synchronized (lock) {
            openDocuments.remove(uri);
            if (server != null) {
                server.getTextDocumentService().didClose(new DidCloseTextDocumentParams(new TextDocumentIdentifier(uri)));
            }
        }
    }

    @Override
    public CompletableFuture<List<CompletionItem>> complete(Path file, TextPosition position) {
        LanguageServer ready = readyServer();
        if (ready == null || !isJava(file)) {
            return CompletableFuture.completedFuture(List.of());
        }
        CompletionParams params = new CompletionParams(new TextDocumentIdentifier(LspConversions.uri(file)), LspConversions.position(position));
        return ready.getTextDocumentService().completion(params).thenApply(result -> {
            List<org.eclipse.lsp4j.CompletionItem> items = result.isLeft() ? result.getLeft() : result.getRight().getItems();
            return items.stream().limit(MAX_COMPLETIONS).map(LspConversions::completion).toList();
        });
    }

    @Override
    public CompletableFuture<List<Location>> definition(Path file, TextPosition position) {
        LanguageServer ready = readyServer();
        if (ready == null || !isJava(file)) {
            return CompletableFuture.completedFuture(List.of());
        }
        DefinitionParams params = new DefinitionParams(new TextDocumentIdentifier(LspConversions.uri(file)), LspConversions.position(position));
        return ready.getTextDocumentService().definition(params).thenApply(result -> {
            List<Location> locations = new ArrayList<>();
            if (result == null) {
                return locations;
            }
            if (result.isLeft()) {
                result.getLeft().forEach(l -> locations.add(LspConversions.location(l)));
            } else {
                result.getRight().forEach(l -> locations.add(LspConversions.location(l)));
            }
            return locations;
        });
    }

    @Override
    public CompletableFuture<List<Symbol>> workspaceSymbols(String query) {
        LanguageServer ready = readyServer();
        if (ready == null || query.isBlank()) {
            return CompletableFuture.completedFuture(List.of());
        }
        return ready.getWorkspaceService().symbol(new WorkspaceSymbolParams(query)).thenApply(result -> {
            List<Symbol> symbols = new ArrayList<>();
            if (result == null) {
                return symbols;
            }
            if (result.isLeft()) {
                result.getLeft().forEach(s -> symbols.add(new Symbol(s.getName(), nullToEmpty(s.getContainerName()),
                        LspConversions.symbolKind(s.getKind()), LspConversions.location(s.getLocation()))));
            } else {
                result.getRight().forEach(s -> {
                    Location location = s.getLocation().isLeft() ? LspConversions.location(s.getLocation().getLeft())
                            : new Location(LspConversions.path(s.getLocation().getRight().getUri()), s.getLocation().getRight().getUri(), null);
                    symbols.add(new Symbol(s.getName(), nullToEmpty(s.getContainerName()), LspConversions.symbolKind(s.getKind()), location));
                });
            }
            return symbols;
        });
    }

    @Override
    public CompletableFuture<List<OutlineNode>> outline(Path file) {
        LanguageServer ready = readyServer();
        if (ready == null || !isJava(file)) {
            return CompletableFuture.completedFuture(List.of());
        }
        DocumentSymbolParams params = new DocumentSymbolParams(new TextDocumentIdentifier(LspConversions.uri(file)));
        return ready.getTextDocumentService().documentSymbol(params).thenApply(result -> {
            List<OutlineNode> nodes = new ArrayList<>();
            if (result != null) {
                for (var item : result) {
                    if (item.isRight()) {
                        nodes.add(outlineNode(item.getRight()));
                    }
                }
            }
            return nodes;
        });
    }

    private static OutlineNode outlineNode(DocumentSymbol symbol) {
        List<OutlineNode> children = symbol.getChildren() == null ? List.of()
                : symbol.getChildren().stream().map(JdtlsLanguageService::outlineNode).toList();
        return new OutlineNode(symbol.getName(), nullToEmpty(symbol.getDetail()), LspConversions.symbolKind(symbol.getKind()),
                LspConversions.range(symbol.getRange()), LspConversions.range(symbol.getSelectionRange()), children);
    }

    @Override
    public CompletableFuture<RunTarget> prepareRun(Path file) {
        JdtlsServer ready = readyServer();
        if (ready == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("The Java server is still starting. Try again in a moment."));
        }
        String uri = LspConversions.uri(file);
        return ready.buildWorkspace(false).thenCompose(result -> {
            String outcome = buildOutcome(result);
            if (outcome.equals("FAILED") || outcome.equals("CANCELLED")) {
                throw new BuildFailedException("Build " + outcome.toLowerCase() + ". See the Problems tool window.");
            }
            boolean withErrors = outcome.equals("WITH_ERROR");
            ExecuteCommandParams classpath = new ExecuteCommandParams("java.project.getClasspaths",
                    List.of(uri, Map.of("scope", "runtime")));
            return ready.getWorkspaceService().executeCommand(classpath).thenApply(answer -> runTarget(answer, withErrors));
        });
    }

    /** jdtls sends the build status as an enum ordinal or name, depending on the version. */
    private static String buildOutcome(Object result) {
        String[] names = {"FAILED", "SUCCEED", "WITH_ERROR", "CANCELLED"};
        if (result instanceof JsonPrimitive primitive) {
            if (primitive.isNumber()) {
                int index = primitive.getAsInt();
                return index >= 0 && index < names.length ? names[index] : "FAILED";
            }
            return primitive.getAsString();
        }
        if (result instanceof Number number) {
            return names[Math.clamp(number.intValue(), 0, names.length - 1)];
        }
        return String.valueOf(result);
    }

    private RunTarget runTarget(Object answer, boolean withErrors) {
        JsonObject json = answer instanceof JsonObject object ? object : new Gson().toJsonTree(answer).getAsJsonObject();
        List<String> classpath = strings(json, "classpaths");
        List<String> modulepath = strings(json, "modulepaths");
        Path root = projectRoot;
        if (json.has("projectRoot") && !json.get("projectRoot").isJsonNull()) {
            Path reported = LspConversions.path(json.get("projectRoot").getAsString());
            if (reported != null) {
                root = reported;
            }
        }
        return new RunTarget(root, classpath, modulepath, withErrors);
    }

    private static List<String> strings(JsonObject json, String member) {
        List<String> values = new ArrayList<>();
        if (json.has(member) && json.get(member).isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray(member)) {
                values.add(element.getAsString());
            }
        }
        return values;
    }

    @Override
    public void onDiagnostics(DiagnosticsListener listener) {
        diagnosticsListeners.add(listener);
    }

    @Override
    public void onStatus(StatusListener listener) {
        statusListeners.add(listener);
        listener.statusChanged(status);
    }

    @Override
    public void close() {
        JdtlsServer running;
        Process runningProcess;
        synchronized (lock) {
            running = server;
            runningProcess = process;
            server = null;
        }
        publishStatus(ServerStatus.of(ServerStatus.State.STOPPED, ""));
        if (running != null) {
            try {
                running.shutdown().get(5, TimeUnit.SECONDS);
                running.exit();
            } catch (Exception e) {
                LOG.log(System.Logger.Level.WARNING, "jdtls did not shut down cleanly", e);
            }
        }
        if (runningProcess != null) {
            try {
                if (!runningProcess.waitFor(5, TimeUnit.SECONDS)) {
                    runningProcess.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                runningProcess.destroyForcibly();
            }
        }
        executor.shutdownNow();
    }

    private JdtlsServer readyServer() {
        synchronized (lock) {
            return status.isReady() ? server : null;
        }
    }

    private void publishDiagnostics(PublishDiagnosticsParams params) {
        Path file = LspConversions.path(params.getUri());
        if (file == null) {
            return;
        }
        List<Diagnostic> diagnostics = params.getDiagnostics().stream().map(LspConversions::diagnostic).toList();
        diagnosticsListeners.forEach(listener -> listener.diagnosticsChanged(file, diagnostics));
    }

    private void publishStatus(ServerStatus newStatus) {
        status = newStatus;
        statusListeners.forEach(listener -> listener.statusChanged(newStatus));
    }

    private static boolean isJava(Path file) {
        return file.getFileName().toString().endsWith(".java");
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }
}
