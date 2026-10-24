package am.ayb.tui;

import am.ayb.core.lang.LanguageService;
import am.ayb.core.project.Project;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.TuiRunner;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/** Runs the workbench full-screen in the current terminal until the user quits. */
public final class AybTerminal {

    // DECSCUSR: a steady bar caret reads as "text editor"; 0 restores the user's own cursor style.
    private static final String BAR_CURSOR = "\u001b[6 q";
    private static final String DEFAULT_CURSOR = "\u001b[0 q";

    private AybTerminal() {
    }

    public static void run(Project project, LanguageService language, List<Path> filesToOpen) throws Exception {
        TuiConfig config = TuiConfig.builder()
                // Let the terminal layer own the cursor: it shows it when a frame places the caret
                // and hides it otherwise. With hideCursor(true) it is hidden behind its back and never comes back.
                .hideCursor(false)
                .mouseCapture(true)
                .bracketedPaste(true)
                .tickRate(Duration.ofMillis(50))
                .build();
        try (TuiRunner runner = TuiRunner.create(config)) {
            Workbench workbench = new Workbench(project, language, runner::runOnRenderThread, runner::quit);
            filesToOpen.forEach(file -> workbench.openFile(file, null));
            runner.setWindowTitle(workbench.windowTitle());
            runner.backend().writeRaw(BAR_CURSOR);
            try {
                runner.run((event, r) -> workbench.handle(event), workbench::render);
            } finally {
                runner.backend().writeRaw(DEFAULT_CURSOR);
                runner.backend().flush();
            }
        }
    }
}
