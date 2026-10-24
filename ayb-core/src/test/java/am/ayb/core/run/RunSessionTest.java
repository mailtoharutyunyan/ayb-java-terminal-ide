package am.ayb.core.run;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class RunSessionTest {

    @TempDir
    Path dir;

    @Test
    void capturesOutputAndTheExitCode() throws Exception {
        RunSession session = new RunSession("demo");
        CompletableFuture<Integer> exit = new CompletableFuture<>();

        session.start(List.of("sh", "-c", "echo hello; echo oops >&2; exit 3"), dir, () -> { }, exit::complete);

        assertThat(exit.get(10, TimeUnit.SECONDS)).isEqualTo(3);
        assertThat(session.console().lines()).extracting(Console.Line::text)
                .contains("hello", "oops", "Process finished with exit code 3");
        assertThat(session.isRunning()).isFalse();
    }

    @Test
    void stopEndsALongRunningProgram() throws Exception {
        RunSession session = new RunSession("sleeper");
        CompletableFuture<Integer> exit = new CompletableFuture<>();
        session.start(List.of("sh", "-c", "echo ready; sleep 30"), dir, () -> { }, exit::complete);

        Thread.sleep(300);
        session.stop();

        assertThat(exit.get(10, TimeUnit.SECONDS)).isNotZero();
        assertThat(session.console().lines()).extracting(Console.Line::text).anyMatch(l -> l.startsWith("Process stopped"));
    }

    @Test
    void foldsTheClassPathInTheShownCommand() {
        String shown = RunSession.displayCommand(List.of("/jdk/bin/java", "-cp", "a.jar" + java.io.File.pathSeparator + "b", "demo.Main"));

        assertThat(shown).isEqualTo("/jdk/bin/java -cp <2 entries> demo.Main");
    }
}
