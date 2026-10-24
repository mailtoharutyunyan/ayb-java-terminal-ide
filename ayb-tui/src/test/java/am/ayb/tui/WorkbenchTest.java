package am.ayb.tui;

import am.ayb.core.lang.CompletionItem;
import am.ayb.core.lang.LanguageService;
import am.ayb.core.lang.Location;
import am.ayb.core.lang.OutlineNode;
import am.ayb.core.lang.ServerStatus;
import am.ayb.core.lang.Symbol;
import am.ayb.core.project.Project;
import am.ayb.core.text.TextPosition;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.layout.Rect;
import dev.tamboui.terminal.Frame;
import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.KeyModifiers;
import dev.tamboui.tui.event.MouseButton;
import dev.tamboui.tui.event.MouseEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/** Renders the whole screen into an in-memory buffer and checks what ends up where. */
class WorkbenchTest {

    @TempDir
    Path root;

    private static final int TAB_ROW = 1;          // row 0 is the main toolbar
    private static final int FIRST_CODE_ROW = 3;   // tabs, then the tab underline, then code

    private Workbench workbench;

    @BeforeEach
    void openProject() throws IOException {
        write("pom.xml", "<project/>");
        write("src/main/java/dev/demo/Main.java", """
                package dev.demo;

                public class Main {
                    public static void main(String[] args) {
                        System.out.println("hi");
                    }
                }
                """);
        workbench = new Workbench(new Project(root), new QuietLanguageService(), Runnable::run, () -> { });
    }

    @Test
    void treeLabelsSitRightAfterTheirIcons() {
        List<String> screen = render(100, 24);

        String rootRow = screen.subList(TAB_ROW + 1, screen.size()).stream().filter(line -> line.contains(root.getFileName().toString().substring(0, 8))).findFirst().orElseThrow();
        // chevron, space, icon, space, name — no gaps in between
        assertThat(rootRow).containsPattern("\\S \\S " + root.getFileName().toString().substring(0, 8));
        assertThat(screen).anyMatch(line -> line.matches(".*\\S \\S src.*"));
        assertThat(screen).anyMatch(line -> line.contains("pom.xml"));
    }

    @Test
    void openedFileShowsTabLineNumbersAndCode() {
        workbench.openFile(root.resolve("src/main/java/dev/demo/Main.java"), new TextPosition(3, 4));

        List<String> screen = render(100, 24);

        assertThat(screen.get(TAB_ROW)).contains("Main.java");
        assertThat(screen).anyMatch(line -> line.matches(".*\\s1\\s+package dev\\.demo;.*"));
        assertThat(screen).anyMatch(line -> line.contains("System.out.println(\"hi\");"));
        assertThat(screen.getLast()).contains("4:5").contains("UTF-8");
    }

    @Test
    void toolbarShowsTheProjectAndStatusBarShowsTheFilePath() {
        workbench.openFile(root.resolve("pom.xml"), null);
        List<String> screen = render(140, 30);

        assertThat(screen.getFirst()).contains(root.getFileName().toString());
        assertThat(screen.getLast()).contains(root.getFileName() + " › pom.xml").contains("1:1");
    }


    @Test
    void searchFindsAFileAndEnterOpensIt() {
        render(100, 24);
        workbench.handle(KeyEvent.ofChar('p', KeyModifiers.CTRL));
        for (char c : "main".toCharArray()) {
            workbench.handle(KeyEvent.ofChar(c));
        }
        // The file index is built on a background thread; give it a moment.
        List<String> withPopup = render(100, 24);
        for (int i = 0; i < 40 && withPopup.stream().noneMatch(line -> line.contains("Main.java")); i++) {
            sleep(50);
            withPopup = render(100, 24);
        }
        assertThat(withPopup).anyMatch(line -> line.contains("Main.java") && line.contains("src/main/java/dev/demo"));

        workbench.handle(KeyEvent.ofKey(KeyCode.ENTER));

        assertThat(render(100, 24).get(TAB_ROW)).contains("Main.java");
    }

    @Test
    void doubleClickingATreeRowOpensTheFile() {
        List<String> screen = render(100, 24);
        int pomRow = rowOf(screen, "pom.xml");
        int pomColumn = columnOf(screen.get(pomRow), "pom.xml");

        workbench.handle(MouseEvent.press(MouseButton.LEFT, pomColumn, pomRow));
        workbench.handle(MouseEvent.release(MouseButton.LEFT, pomColumn, pomRow));
        workbench.handle(MouseEvent.press(MouseButton.LEFT, pomColumn, pomRow));

        List<String> after = render(100, 24);
        assertThat(after.get(TAB_ROW)).contains("pom.xml");
        assertThat(after).anyMatch(line -> line.contains("<project/>"));
    }

    @Test
    void clickingInTheEditorPlacesTheCaretAndTypingEditsTheFile() {
        workbench.openFile(root.resolve("src/main/java/dev/demo/Main.java"), null);
        List<String> screen = render(100, 24);
        int row = rowOf(screen, "System.out.println");
        int column = columnOf(screen.get(row), "\"hi\"") + 1;

        workbench.handle(MouseEvent.press(MouseButton.LEFT, column, row));
        workbench.handle(MouseEvent.release(MouseButton.LEFT, column, row));
        for (char c : "oh, ".toCharArray()) {
            workbench.handle(KeyEvent.ofChar(c));
        }

        List<String> after = render(100, 24);
        assertThat(after).anyMatch(line -> line.contains("System.out.println(\"oh, hi\");"));
        assertThat(after.getLast()).contains("5:33");
        assertThat(after.get(TAB_ROW)).contains("●");   // the tab shows unsaved changes
    }

    @Test
    void wheelScrollsTheEditorWithoutMovingTheCaret() {
        StringBuilder text = new StringBuilder();
        for (int i = 1; i <= 200; i++) {
            text.append("int line").append(i).append(" = ").append(i).append(";\n");
        }
        Path big = root.resolve("Big.java");
        try {
            Files.writeString(big, text.toString());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        workbench.openFile(big, null);
        render(100, 24);

        for (int i = 0; i < 5; i++) {
            workbench.handle(MouseEvent.scrollDown(60, 10));
        }

        List<String> after = render(100, 24);
        assertThat(after.get(FIRST_CODE_ROW)).contains("int line16 = 16;");
        assertThat(after.getLast()).contains("1:1");
    }

    /** Screen column of some text; icons are surrogate pairs, so string indexes are not columns. */
    private static int columnOf(String line, String text) {
        return line.codePointCount(0, line.indexOf(text));
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static int rowOf(List<String> screen, String text) {
        for (int i = 0; i < screen.size(); i++) {
            if (screen.get(i).contains(text)) {
                return i;
            }
        }
        throw new AssertionError("Not on screen: " + text);
    }

    private List<String> render(int width, int height) {
        Buffer buffer = Buffer.empty(new Rect(0, 0, width, height));
        workbench.render(Frame.forTesting(buffer));
        List<String> lines = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            StringBuilder line = new StringBuilder();
            for (int x = 0; x < width; x++) {
                line.append(buffer.get(x, y).symbol());
            }
            lines.add(line.toString());
        }
        if (Boolean.getBoolean("ayb.printScreen")) {
            lines.forEach(System.out::println);
        }
        return lines;
    }

    private void write(String relative, String text) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    /** A language service that never answers, so the test is only about drawing. */
    private static final class QuietLanguageService implements LanguageService {
        @Override public void start() { }
        @Override public void opened(Path file, String text) { }
        @Override public void changed(Path file, String text) { }
        @Override public void saved(Path file) { }
        @Override public void closed(Path file) { }
        @Override public CompletableFuture<List<CompletionItem>> complete(Path file, TextPosition position) { return CompletableFuture.completedFuture(List.of()); }
        @Override public CompletableFuture<List<Location>> definition(Path file, TextPosition position) { return CompletableFuture.completedFuture(List.of()); }
        @Override public CompletableFuture<List<Symbol>> workspaceSymbols(String query) { return CompletableFuture.completedFuture(List.of()); }
        @Override public CompletableFuture<List<OutlineNode>> outline(Path file) { return CompletableFuture.completedFuture(List.of()); }
        @Override public CompletableFuture<am.ayb.core.lang.RunTarget> prepareRun(Path file) { return new CompletableFuture<>(); }
        @Override public void onDiagnostics(DiagnosticsListener listener) { }
        @Override public void onStatus(StatusListener listener) { listener.statusChanged(ServerStatus.of(ServerStatus.State.READY, "")); }
        @Override public void close() { }
    }
}
