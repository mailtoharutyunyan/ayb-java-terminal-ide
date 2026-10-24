package am.ayb.lsp;

import am.ayb.core.lang.RunTarget;
import am.ayb.core.lang.ServerStatus;
import am.ayb.core.run.Console;
import am.ayb.core.run.RunSession;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Builds a project with jdtls, asks it for the runtime class path, and runs the main class. */
@Tag("integration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RunIntegrationTest {

    @TempDir
    static Path workspace;

    private Path project;
    private JdtlsLanguageService service;

    @BeforeAll
    void startServer() throws Exception {
        project = copy(Path.of("src/test/resources/fixtures/hello-run"), workspace.resolve("hello-run"));
        service = new JdtlsLanguageService(project, AybDirectories.forCurrentUser(), JdtlsDistribution.PINNED);
        CountDownLatch ready = new CountDownLatch(1);
        service.onStatus(status -> {
            if (status.state() == ServerStatus.State.READY) {
                ready.countDown();
            }
        });
        service.start();
        assertThat(ready.await(5, TimeUnit.MINUTES)).isTrue();
    }

    @AfterAll
    void stopServer() {
        service.close();
    }

    @Test
    void buildsAndRunsTheMainClass() throws Exception {
        Path hello = project.resolve("src/main/java/demo/Hello.java");

        RunTarget target = service.prepareRun(hello).get(3, TimeUnit.MINUTES);

        assertThat(target.compiledWithErrors()).isFalse();
        assertThat(target.classpath()).anyMatch(entry -> entry.endsWith("classes"));

        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", String.join(File.pathSeparator, target.classpath()), "demo.Hello"));
        RunSession session = new RunSession("Hello");
        CompletableFuture<Integer> exit = new CompletableFuture<>();
        session.start(command, target.workingDirectory(), () -> { }, exit::complete);

        assertThat(exit.get(1, TimeUnit.MINUTES)).isZero();
        List<Console.Line> lines = session.console().lines();
        assertThat(lines).extracting(Console.Line::text).contains("Hello from a program run by Ayb", "green text");
        Console.Run green = lines.stream().filter(l -> l.text().equals("green text")).findFirst().orElseThrow().runs().getFirst();
        assertThat(green.style().foreground()).isNotEqualTo(-1);
    }

    private static Path copy(Path source, Path destination) throws IOException {
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.toList()) {
                Path target = destination.resolve(source.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target);
                }
            }
        }
        return destination.toRealPath();
    }
}
