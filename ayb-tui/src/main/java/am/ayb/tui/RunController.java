package am.ayb.tui;

import am.ayb.core.lang.LanguageService;
import am.ayb.core.lang.RunTarget;
import am.ayb.core.run.Console;
import am.ayb.core.run.MainClass;
import am.ayb.core.run.RunSession;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/**
 * Runs main classes the way IntelliJ's Run action does: save, build, then start the JVM
 * with the project's runtime class path. Keeps the last configuration for Rerun.
 */
final class RunController {

    /** What was run, so Rerun can repeat it. */
    record Configuration(Path file, MainClass main) {

        String name() {
            return main.simpleName();
        }
    }

    private final LanguageService language;
    private final Consumer<Runnable> ui;
    private final Runnable changed;
    private Configuration last;
    private RunSession session;
    private boolean building;

    /**
     * @param ui      posts work to the render thread
     * @param changed called on the render thread whenever the console or the state changes
     */
    RunController(LanguageService language, Consumer<Runnable> ui, Runnable changed) {
        this.language = language;
        this.ui = ui;
        this.changed = changed;
    }

    Configuration lastConfiguration() {
        return last;
    }

    RunSession session() {
        return session;
    }

    boolean isRunning() {
        return building || (session != null && session.isRunning());
    }

    /** Builds and runs a main class. Any previous run is stopped first, as with IntelliJ's single-instance configurations. */
    void run(Configuration configuration) {
        stop();
        last = configuration;
        RunSession next = new RunSession(configuration.name());
        session = next;
        building = true;
        next.console().system("Building " + configuration.name() + "…", Console.Source.SYSTEM);
        changed.run();

        language.prepareRun(configuration.file()).whenComplete((target, failure) -> ui.accept(() -> {
            if (session != next) {
                return;   // a newer run replaced this one while it was building
            }
            building = false;
            if (failure != null) {
                Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
                next.console().system(cause.getMessage() == null ? cause.toString() : cause.getMessage(), Console.Source.ERROR);
                changed.run();
                return;
            }
            start(next, configuration, target);
        }));
    }

    void rerun() {
        if (last != null) {
            run(last);
        }
    }

    void stop() {
        building = false;
        if (session != null) {
            session.stop();
        }
    }

    private void start(RunSession next, Configuration configuration, RunTarget target) {
        if (target.compiledWithErrors()) {
            next.console().system("Some files in the project have compile errors; running the classes that compiled.", Console.Source.ERROR);
        }
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-Dfile.encoding=UTF-8");
        if (!target.modulepath().isEmpty()) {
            command.add("--module-path");
            command.add(String.join(File.pathSeparator, target.modulepath()));
        }
        if (!target.classpath().isEmpty()) {
            command.add("-cp");
            command.add(String.join(File.pathSeparator, target.classpath()));
        }
        command.add(configuration.main().qualifiedName());
        try {
            next.start(command, target.workingDirectory(), () -> ui.accept(changed), code -> ui.accept(changed));
        } catch (IOException e) {
            next.console().system("Could not start java: " + e.getMessage(), Console.Source.ERROR);
        }
        changed.run();
    }
}
