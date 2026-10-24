package am.ayb.core.run;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

/**
 * One run of a program: its process, its console, and a way to stop it. Output is read on
 * a background thread and appended to the console as it arrives.
 */
public final class RunSession {

    private final String name;
    private final Console console = new Console();
    private volatile Process process;
    private volatile Integer exitCode;
    private volatile boolean stopRequested;

    public RunSession(String name) {
        this.name = name;
    }

    public String name() {
        return name;
    }

    public Console console() {
        return console;
    }

    public boolean isRunning() {
        Process running = process;
        return running != null && running.isAlive();
    }

    /** Null while running or before start. */
    public Integer exitCode() {
        return exitCode;
    }

    /**
     * Starts the command; {@code onOutput} runs after each chunk of output, {@code onExit}
     * once with the exit code. Both are called on a background thread.
     */
    public void start(List<String> command, Path workingDirectory, Runnable onOutput, IntConsumer onExit) throws IOException {
        console.system(displayCommand(command), Console.Source.SYSTEM);
        ProcessBuilder builder = new ProcessBuilder(command)
                .directory(workingDirectory.toFile())
                .redirectErrorStream(true);
        builder.environment().putIfAbsent("TERM", "xterm-256color");
        Process started = builder.start();
        started.getOutputStream().close();   // the program reads no input in v0.2: EOF instead of a hang
        process = started;

        Thread.ofVirtual().name("ayb-run-" + name).start(() -> {
            try (InputStream in = started.getInputStream(); Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                char[] buffer = new char[8192];
                for (int read; (read = reader.read(buffer)) != -1; ) {
                    console.append(new String(buffer, 0, read));
                    onOutput.run();
                }
            } catch (IOException e) {
                console.system("Reading output failed: " + e.getMessage(), Console.Source.ERROR);
            }
            int code = waitForExit(started);
            exitCode = code;
            String verb = stopRequested ? "Process stopped" : "Process finished";
            console.system("", Console.Source.SYSTEM);
            console.system(verb + " with exit code " + code, code == 0 ? Console.Source.SYSTEM : Console.Source.ERROR);
            onOutput.run();
            onExit.accept(code);
        });
    }

    /** Asks the program to stop, and kills it if it has not stopped after two seconds. */
    public void stop() {
        Process running = process;
        if (running == null || !running.isAlive()) {
            return;
        }
        stopRequested = true;
        running.descendants().forEach(ProcessHandle::destroy);
        running.destroy();
        Thread.ofVirtual().start(() -> {
            try {
                if (!running.waitFor(2, TimeUnit.SECONDS)) {
                    running.descendants().forEach(ProcessHandle::destroyForcibly);
                    running.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private static int waitForExit(Process process) {
        try {
            return process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }
    }

    /** The command as IntelliJ shows it: the java binary and main class, with the long class path folded. */
    static String displayCommand(List<String> command) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < command.size(); i++) {
            String part = command.get(i);
            if ((part.equals("-cp") || part.equals("-classpath") || part.equals("--class-path") || part.equals("-p")
                    || part.equals("--module-path")) && i + 1 < command.size()) {
                int entries = command.get(i + 1).split(java.io.File.pathSeparator).length;
                text.append(part).append(" <").append(entries).append(entries == 1 ? " entry> " : " entries> ");
                i++;
                continue;
            }
            text.append(part).append(' ');
        }
        return text.toString().strip();
    }
}
