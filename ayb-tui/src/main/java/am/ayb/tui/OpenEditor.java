package am.ayb.tui;

import am.ayb.core.editor.Document;
import am.ayb.core.lang.Diagnostic;
import am.ayb.core.project.FileKind;
import am.ayb.core.syntax.JavaLexer;

import java.util.ArrayList;
import java.util.List;

/** One editor tab: the document plus what the view remembers about it (scroll, highlighting, problems). */
final class OpenEditor {

    static final int TAB_WIDTH = 4;

    final Document document;
    final FileKind kind;
    int scrollTop;
    int scrollLeft;
    boolean followCaret = true;   // scroll to the caret on the next frame; the mouse wheel turns this off
    List<Diagnostic> diagnostics = List.of();
    List<am.ayb.core.lang.OutlineNode> outline = List.of();
    int outlineVersion = -1;   // document version the outline was computed for
    int outlineRequested = -1; // version an outline request is in flight for

    private int mainVersion = -1;
    private java.util.Optional<am.ayb.core.run.MainClass> mainClass = java.util.Optional.empty();
    private int highlightedVersion = -1;
    private List<JavaLexer.LineTokens> highlighting = List.of();

    OpenEditor(Document document) {
        this.document = document;
        this.kind = FileKind.of(document.file().getFileName().toString());
    }

    String title() {
        return document.file().getFileName().toString();
    }

    /** Token spans for every line, recomputed only when the text changed since the last frame. */
    List<JavaLexer.LineTokens> highlighting() {
        if (kind != FileKind.JAVA) {
            return List.of();
        }
        if (highlightedVersion != document.version()) {
            List<JavaLexer.LineTokens> lines = new ArrayList<>(document.buffer().lineCount());
            JavaLexer.State state = JavaLexer.State.NORMAL;
            for (int i = 0; i < document.buffer().lineCount(); i++) {
                JavaLexer.LineTokens tokens = JavaLexer.lexLine(document.buffer().line(i), state);
                lines.add(tokens);
                state = tokens.endState();
            }
            highlighting = lines;
            highlightedVersion = document.version();
        }
        return highlighting;
    }

    /** The runnable main class of this file, if any; recomputed only after edits. */
    java.util.Optional<am.ayb.core.run.MainClass> mainClass() {
        if (mainVersion != document.version()) {
            java.util.List<String> lines = new java.util.ArrayList<>(document.buffer().lineCount());
            for (int i = 0; i < document.buffer().lineCount(); i++) {
                lines.add(document.buffer().line(i));
            }
            mainClass = am.ayb.core.run.MainClass.find(document.file().getFileName().toString(), lines);
            mainVersion = document.version();
        }
        return mainClass;
    }

    long errorCount() {
        return diagnostics.stream().filter(Diagnostic::isError).count();
    }

    /** Screen column of a character, with tabs expanded to the next multiple of {@link #TAB_WIDTH}. */
    static int visualColumn(String line, int column) {
        int visual = 0;
        for (int i = 0; i < Math.min(column, line.length()); i++) {
            visual = line.charAt(i) == '\t' ? (visual / TAB_WIDTH + 1) * TAB_WIDTH : visual + 1;
        }
        return visual;
    }

    /** The character index at a screen column; the inverse of {@link #visualColumn}. */
    static int column(String line, int visual) {
        int x = 0;
        for (int i = 0; i < line.length(); i++) {
            int next = line.charAt(i) == '\t' ? (x / TAB_WIDTH + 1) * TAB_WIDTH : x + 1;
            if (visual < next) {
                return visual - x > (next - x) / 2 ? i + 1 : i;
            }
            x = next;
        }
        return line.length();
    }
}
