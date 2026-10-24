package am.ayb.lsp;

import am.ayb.core.lang.CompletionItem;
import am.ayb.core.lang.Diagnostic;
import am.ayb.core.lang.Location;
import am.ayb.core.lang.OutlineNode;
import am.ayb.core.lang.Symbol;
import am.ayb.core.lang.ServerStatus;
import am.ayb.core.text.TextPosition;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts a real jdtls against a tiny Maven project. The first run downloads jdtls
 * into the user cache (about 50 MB), later runs reuse it.
 */
@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class JdtlsLanguageServiceIntegrationTest {

    @TempDir
    static Path workspace;

    private Path project;
    private Path app;
    private JdtlsLanguageService service;
    private final Map<Path, List<Diagnostic>> diagnostics = new ConcurrentHashMap<>();
    private final CountDownLatch appDiagnosed = new CountDownLatch(1);

    @BeforeAll
    void startServer() throws Exception {
        project = copyFixture("hello-maven", workspace);
        app = project.resolve("src/main/java/demo/App.java").toRealPath();

        service = new JdtlsLanguageService(project, AybDirectories.forCurrentUser(), JdtlsDistribution.PINNED);
        CountDownLatch ready = new CountDownLatch(1);
        service.onStatus(status -> {
            if (status.state() == ServerStatus.State.READY) {
                ready.countDown();
            }
        });
        service.onDiagnostics((file, list) -> {
            diagnostics.put(file, list);
            if (file.equals(app) && list.stream().anyMatch(Diagnostic::isError)) {
                appDiagnosed.countDown();
            }
        });
        service.start();
        service.opened(app, Files.readString(app));

        assertThat(ready.await(5, TimeUnit.MINUTES)).as("jdtls reached READY").isTrue();
    }

    @AfterAll
    void stopServer() {
        if (service != null) {
            service.close();
        }
    }

    @Test
    void reportsTheTypeMismatchInApp() throws Exception {
        assertThat(appDiagnosed.await(2, TimeUnit.MINUTES)).as("diagnostics for App.java").isTrue();

        List<Diagnostic> errors = diagnostics.get(app).stream().filter(Diagnostic::isError).toList();
        assertThat(errors).hasSize(1);
        assertThat(errors.getFirst().message()).contains("Type mismatch");
        assertThat(errors.getFirst().range().start().line()).isEqualTo(7);
    }

    @Test
    void completesMembersOfSystemOut() throws Exception {
        // Line 6 is "        System.out.println(message);" — ask right after "System.out."
        TextPosition afterDot = new TextPosition(6, "        System.out.".length());
        List<CompletionItem> items = service.complete(app, afterDot).get(1, TimeUnit.MINUTES);

        assertThat(items).extracting(CompletionItem::label).anyMatch(label -> label.startsWith("println"));
    }

    @Test
    void jumpsToTheGreetMethod() throws Exception {
        // Line 5 is "        String message = new Greeter().greet("Ayb");" — the caret sits on "greet".
        String line = "        String message = new Greeter().greet(\"Ayb\");";
        TextPosition onGreet = new TextPosition(5, line.indexOf("greet") + 1);
        List<Location> locations = service.definition(app, onGreet).get(1, TimeUnit.MINUTES);

        assertThat(locations).hasSize(1);
        assertThat(locations.getFirst().file()).hasFileName("Greeter.java");
        assertThat(locations.getFirst().range().start().line()).isEqualTo(4);
    }

    @Test
    void outlinesClassesAndTheirMembers() throws Exception {
        List<OutlineNode> outline = service.outline(app).get(1, TimeUnit.MINUTES);

        // jdtls lists the package declaration first, then the top-level types.
        assertThat(outline).extracting(OutlineNode::name, OutlineNode::kind).containsExactly(
                org.assertj.core.groups.Tuple.tuple("demo", Symbol.Kind.PACKAGE),
                org.assertj.core.groups.Tuple.tuple("App", Symbol.Kind.CLASS));
        assertThat(outline.get(1).children()).extracting(OutlineNode::name).anyMatch(name -> name.startsWith("main"));
    }

    private static Path copyFixture(String name, Path target) throws IOException {
        Path source = Path.of("src/test/resources/fixtures", name);
        Path destination = target.resolve(name);
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.toList()) {
                Path copy = destination.resolve(source.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(copy);
                } else {
                    Files.copy(file, copy);
                }
            }
        }
        return destination.toRealPath();
    }
}
