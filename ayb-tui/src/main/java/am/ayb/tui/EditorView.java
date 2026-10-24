package am.ayb.tui;

import am.ayb.core.editor.Document;
import am.ayb.core.lang.Diagnostic;
import am.ayb.core.lang.OutlineNode;
import am.ayb.core.syntax.JavaLexer;
import am.ayb.core.text.TextPosition;
import am.ayb.core.text.TextRange;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;
import dev.tamboui.terminal.Frame;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The editor area: a tab strip with the active tab underlined, the code with its gutter,
 * the problems widget in the top-right corner and breadcrumbs along the bottom.
 */
final class EditorView {

    private record TabSpan(int start, int end, int closeX) {
    }

    private record Crumb(int start, int end, OutlineNode node) {
    }

    private final List<TabSpan> tabSpans = new ArrayList<>();
    private final List<Crumb> crumbs = new ArrayList<>();
    private Rect tabRow = Rect.ZERO;
    private Rect textArea = Rect.ZERO;
    private Rect problemsWidget = Rect.ZERO;
    private final java.util.Set<Integer> runMarkerRows = new java.util.HashSet<>();   // screen rows showing ▶
    private int gutterWidth;

    // ---- layout queries used by mouse handling ------------------------------------------

    boolean inTabs(int x, int y) {
        return tabRow.contains(x, y);
    }

    boolean inText(int x, int y) {
        return y >= textArea.top() && y < textArea.bottom() && x >= textArea.left() - gutterWidth && x < textArea.right();
    }

    /** True for a click on a ▶ in the gutter. */
    boolean onRunMarker(int x, int y) {
        return runMarkerRows.contains(y) && x >= textArea.left() - gutterWidth && x < textArea.left() - 1;
    }

    boolean onProblemsWidget(int x, int y) {
        return problemsWidget.contains(x, y);
    }

    Optional<OutlineNode> crumbAt(int x, int y) {
        if (y != textArea.bottom()) {
            return Optional.empty();
        }
        return crumbs.stream().filter(c -> x >= c.start() && x < c.end()).map(Crumb::node).findFirst();
    }

    Optional<int[]> tabAt(int x) {
        for (int i = 0; i < tabSpans.size(); i++) {
            TabSpan span = tabSpans.get(i);
            if (x >= span.start() && x < span.end()) {
                return Optional.of(new int[]{i, x >= span.closeX() - 1 && x <= span.closeX() + 1 ? 1 : 0});
            }
        }
        return Optional.empty();
    }

    TextPosition positionAt(OpenEditor editor, int x, int y) {
        Document doc = editor.document;
        int line = Math.clamp(editor.scrollTop + (y - textArea.top()), 0, doc.buffer().lineCount() - 1);
        int visual = Math.max(0, editor.scrollLeft + (x - textArea.left()));
        return new TextPosition(line, OpenEditor.column(doc.buffer().line(line), visual));
    }

    int pageHeight() {
        return Math.max(1, textArea.height() - 1);
    }

    Optional<int[]> caretCell(OpenEditor editor) {
        TextPosition caret = editor.document.caret();
        int y = textArea.top() + caret.line() - editor.scrollTop;
        int x = textArea.left() + OpenEditor.visualColumn(editor.document.buffer().line(caret.line()), caret.column()) - editor.scrollLeft;
        return textArea.contains(x, y) ? Optional.of(new int[]{x, y}) : Optional.empty();
    }

    // ---- drawing --------------------------------------------------------------------

    void render(Frame frame, Rect area, List<OpenEditor> editors, int active, boolean focused) {
        Buffer buffer = frame.buffer();
        Draw.fill(buffer, area, Theme.EDITOR);
        tabRow = new Rect(area.left(), area.top(), area.width(), 1);
        renderTabs(buffer, editors, active, area.top() + 1);

        Rect body = new Rect(area.left(), area.top() + 2, area.width(), Math.max(0, area.height() - 2));
        crumbs.clear();
        problemsWidget = Rect.ZERO;
        if (editors.isEmpty()) {
            textArea = Rect.ZERO;
            renderWelcome(buffer, body);
            return;
        }
        OpenEditor editor = editors.get(active);
        Rect code = new Rect(body.left(), body.top(), body.width(), Math.max(0, body.height() - 1));
        renderCode(frame, code, editor, focused);
        renderProblemsWidget(buffer, code, editor);
        renderBreadcrumbs(buffer, new Rect(body.left(), body.bottom() - 1, body.width(), 1), editor);
    }

    private void renderTabs(Buffer buffer, List<OpenEditor> editors, int active, int underlineY) {
        tabSpans.clear();
        Style strip = Style.create().fg(Theme.GRAY10).bg(Theme.GRAY1);
        Draw.fill(buffer, tabRow, strip);
        Draw.horizontalLine(buffer, tabRow.left(), tabRow.right(), underlineY, Style.create().fg(Theme.GRAY3).bg(Theme.GRAY1));
        int x = tabRow.left() + 1;
        for (int i = 0; i < editors.size() && x < tabRow.right() - 4; i++) {
            OpenEditor editor = editors.get(i);
            boolean isActive = i == active;
            int start = x;
            Icons.Icon icon = Icons.file(editor.kind);
            x = Draw.text(buffer, x + 1, tabRow.top(), tabRow.right(), icon.glyph(), strip.fg(icon.color())) + 1;
            Style label = strip.fg(isActive ? Theme.GRAY12 : Theme.GRAY10);
            if (editor.errorCount() > 0) {
                label = label.fg(Theme.RED).underlined().underlineColor(Theme.RED_UNDERLINE);
            }
            x = Draw.text(buffer, x, tabRow.top(), tabRow.right(), editor.title(), label);
            x += 1;
            int closeX = x;
            boolean modified = editor.document.isModified();
            x = Draw.text(buffer, x, tabRow.top(), tabRow.right(), modified ? Icons.MODIFIED : Icons.CLOSE,
                    strip.fg(modified ? Theme.GRAY10 : Theme.GRAY7));
            x += 1;
            tabSpans.add(new TabSpan(start, x, closeX));
            if (isActive) {
                for (int ux = start; ux < x; ux++) {
                    buffer.set(ux, underlineY, new Cell("━", Style.create().fg(Theme.BLUE).bg(Theme.GRAY1)));
                }
            }
            x += 1;
        }
    }

    private static final String[][] SHORTCUTS = {
            {"Search everywhere", "Ctrl+P"},
            {"Project view", "Ctrl+T"},
            {"Problems", "Ctrl+G"},
            {"Structure", "Ctrl+K"},
            {"Go to definition", "Ctrl+B"},
            {"Run", "Ctrl+R"},
            {"Complete code", "Ctrl+Space"},
            {"Save", "Ctrl+S"}};

    /** Like IntelliJ's empty editor: a centred list of actions with their shortcuts. */
    private void renderWelcome(Buffer buffer, Rect body) {
        int labelWidth = 20;
        int blockWidth = labelWidth + 12;
        int left = body.left() + Math.max(2, (body.width() - blockWidth) / 2);
        int top = body.top() + Math.max(1, (body.height() - SHORTCUTS.length * 2) / 2);
        Style background = Style.create().bg(Theme.GRAY1);
        for (int i = 0; i < SHORTCUTS.length; i++) {
            int y = top + i * 2;
            Draw.text(buffer, left, y, body.right(), SHORTCUTS[i][0], background.fg(Theme.GRAY7));
            Draw.text(buffer, left + labelWidth, y, body.right(), SHORTCUTS[i][1], background.fg(Theme.BLUE_ICON));
        }
    }

    private void renderCode(Frame frame, Rect body, OpenEditor editor, boolean focused) {
        Buffer buffer = frame.buffer();
        Document doc = editor.document;
        int lineCount = doc.buffer().lineCount();
        int digits = Math.max(2, String.valueOf(lineCount).length());
        gutterWidth = digits + 6;   // 2 margin · number · 1 · marker · 2
        textArea = new Rect(body.left() + gutterWidth, body.top(), Math.max(1, body.width() - gutterWidth - 1), body.height());
        if (editor.followCaret) {
            keepCaretVisible(editor);
        }
        editor.scrollTop = Math.clamp(editor.scrollTop, 0, Math.max(0, lineCount - 1));

        List<JavaLexer.LineTokens> highlighting = editor.highlighting();
        runMarkerRows.clear();
        var main = editor.mainClass();
        TextRange selection = doc.hasSelection() ? doc.selection() : null;
        TextPosition caret = doc.caret();

        for (int row = 0; row < body.height(); row++) {
            int lineIndex = editor.scrollTop + row;
            int y = body.top() + row;
            if (lineIndex >= lineCount) {
                break;
            }
            boolean caretLine = lineIndex == caret.line();
            Color background = caretLine && selection == null ? Theme.CARET_ROW : Theme.GRAY1;
            Draw.fill(buffer, new Rect(body.left(), y, body.width(), 1), Style.create().bg(background));
            renderGutter(buffer, body.left(), y, digits, lineIndex, caretLine, editor.diagnostics, background);
            if (main.isPresent() && (main.get().classLine() == lineIndex || main.get().mainLine() == lineIndex)
                    && editor.diagnostics.stream().noneMatch(d -> d.range().start().line() == lineIndex)) {
                buffer.set(body.left() + digits + 3, y, new Cell(Icons.RUN, Style.create().fg(Theme.GREEN).bg(background)));
                runMarkerRows.add(y);
            }
            renderLine(buffer, y, editor, lineIndex, highlighting.isEmpty() ? null : highlighting.get(lineIndex), selection, background);
        }
        renderErrorStripe(buffer, body, editor);

        if (focused) {
            caretCell(editor).ifPresent(cell -> frame.setCursorPosition(cell[0], cell[1]));
        }
    }

    private void renderGutter(Buffer buffer, int left, int y, int digits, int line, boolean caretLine,
                              List<Diagnostic> diagnostics, Color background) {
        Style number = Style.create().fg(caretLine ? Theme.LINE_NUMBER_CURRENT : Theme.LINE_NUMBER).bg(background);
        String label = String.valueOf(line + 1);
        Draw.text(buffer, left + 2 + digits - label.length(), y, left + 2 + digits, label, number);

        Diagnostic.Severity worst = null;
        for (Diagnostic d : diagnostics) {
            if (d.range().start().line() == line && (worst == null || d.severity().ordinal() < worst.ordinal())) {
                worst = d.severity();
            }
        }
        if (worst != null) {
            Icons.Icon icon = Icons.severity(worst);
            buffer.set(left + digits + 3, y, new Cell(icon.glyph(), Style.create().fg(icon.color()).bg(background)));
        }
    }

    /** Marks on the right edge where problems are, like IntelliJ's error stripe next to the scrollbar. */
    private void renderErrorStripe(Buffer buffer, Rect body, OpenEditor editor) {
        int x = body.right() - 1;
        int lineCount = Math.max(1, editor.document.buffer().lineCount());
        for (int y = body.top(); y < body.bottom(); y++) {
            buffer.set(x, y, new Cell(" ", Style.create().bg(Theme.GRAY1)));
        }
        for (Diagnostic d : editor.diagnostics) {
            int y = body.top() + (int) ((long) d.range().start().line() * body.height() / lineCount);
            Color color = Icons.severity(d.severity()).color();
            buffer.set(x, Math.min(y, body.bottom() - 1), new Cell("▐", Style.create().fg(color).bg(Theme.GRAY1)));
        }
    }

    private void renderProblemsWidget(Buffer buffer, Rect code, OpenEditor editor) {
        long errors = editor.errorCount();
        long warnings = editor.diagnostics.stream().filter(d -> d.severity() == Diagnostic.Severity.WARNING).count();
        String text;
        Style style;
        if (errors == 0 && warnings == 0) {
            text = Icons.CHECK;
            style = Style.create().fg(Theme.GREEN).bg(Theme.GRAY1);
        } else {
            text = (errors > 0 ? Icons.ERROR + " " + errors + "  " : "") + (warnings > 0 ? Icons.WARNING + " " + warnings + "  " : "")
                    + Icons.CHEVRON_UP + " " + Icons.CHEVRON_DOWN;
            style = Style.create().fg(errors > 0 ? Theme.RED : Theme.YELLOW).bg(Theme.GRAY1);
        }
        int width = Draw.width(text);
        int x = code.right() - width - 3;
        problemsWidget = new Rect(x, code.top(), width, 1);
        Draw.text(buffer, x, code.top(), code.right(), text, style);
    }

    private void renderBreadcrumbs(Buffer buffer, Rect row, OpenEditor editor) {
        Style base = Style.create().fg(Theme.GRAY10).bg(Theme.GRAY1);
        Draw.fill(buffer, row, base);
        // Like IntelliJ, breadcrumbs start at the type: the package line is not shown.
        List<OutlineNode> path = OutlineNode.pathTo(editor.outline.stream()
                .filter(n -> n.kind() != am.ayb.core.lang.Symbol.Kind.PACKAGE).toList(), editor.document.caret());
        int x = row.left() + gutterWidth;
        for (int i = 0; i < path.size(); i++) {
            OutlineNode node = path.get(i);
            if (i > 0) {
                x = Draw.text(buffer, x + 1, row.top(), row.right(), Icons.SEPARATOR, base.fg(Theme.GRAY7)) + 1;
            }
            int start = x;
            String label = node.name() + (isCallable(node) && !node.name().contains("(") ? "()" : "");
            x = Draw.text(buffer, x, row.top(), row.right(), label, base);
            crumbs.add(new Crumb(start, x, node));
        }
    }

    private static boolean isCallable(OutlineNode node) {
        return node.kind() == am.ayb.core.lang.Symbol.Kind.METHOD || node.kind() == am.ayb.core.lang.Symbol.Kind.CONSTRUCTOR;
    }

    private void renderLine(Buffer buffer, int y, OpenEditor editor, int lineIndex, JavaLexer.LineTokens tokens,
                            TextRange selection, Color background) {
        String line = editor.document.buffer().line(lineIndex);
        Style[] styles = new Style[line.length()];
        java.util.Arrays.fill(styles, Style.create().fg(Theme.TEXT).bg(background));
        if (tokens != null) {
            for (JavaLexer.Token token : tokens.tokens()) {
                Style style = Theme.syntax(token.kind()).bg(background);
                for (int i = token.start(); i < token.end() && i < styles.length; i++) {
                    styles[i] = style;
                }
            }
        }
        for (Diagnostic d : editor.diagnostics) {
            if (!d.range().touchesLine(lineIndex)) {
                continue;
            }
            int from = d.range().start().line() == lineIndex ? d.range().start().column() : 0;
            int to = d.range().end().line() == lineIndex ? d.range().end().column() : line.length();
            Color color = d.isError() ? Theme.RED_UNDERLINE : Icons.severity(d.severity()).color();
            for (int i = Math.max(0, from); i < Math.min(to, styles.length); i++) {
                styles[i] = styles[i].underlined().underlineColor(color);
            }
        }
        if (selection != null && selection.touchesLine(lineIndex)) {
            int from = selection.start().line() == lineIndex ? selection.start().column() : 0;
            int to = selection.end().line() == lineIndex ? selection.end().column() : line.length();
            for (int i = from; i < Math.min(to, styles.length); i++) {
                styles[i] = styles[i].bg(Theme.EDITOR_SELECTION);
            }
            if (selection.end().line() > lineIndex) {
                int x = textArea.left() + OpenEditor.visualColumn(line, line.length()) - editor.scrollLeft;
                if (x >= textArea.left() && x < textArea.right()) {
                    buffer.set(x, y, new Cell(" ", Style.create().bg(Theme.EDITOR_SELECTION)));
                }
            }
        }

        int visual = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            int width = c == '\t' ? OpenEditor.TAB_WIDTH - visual % OpenEditor.TAB_WIDTH : 1;
            for (int w = 0; w < width; w++) {
                int x = textArea.left() + visual + w - editor.scrollLeft;
                if (x >= textArea.left() && x < textArea.right()) {
                    String symbol = c == '\t' || Character.isISOControl(c) ? " " : String.valueOf(c);
                    if (Character.isHighSurrogate(c) && i + 1 < line.length()) {
                        symbol = line.substring(i, i + 2);
                    }
                    buffer.set(x, y, new Cell(symbol, styles[i]));
                }
            }
            if (Character.isHighSurrogate(c)) {
                i++;
            }
            visual += width;
        }
    }

    private void keepCaretVisible(OpenEditor editor) {
        TextPosition caret = editor.document.caret();
        int height = textArea.height();
        int width = textArea.width();
        if (caret.line() < editor.scrollTop) {
            editor.scrollTop = caret.line();
        } else if (caret.line() >= editor.scrollTop + height) {
            editor.scrollTop = caret.line() - height + 1;
        }
        int visual = OpenEditor.visualColumn(editor.document.buffer().line(caret.line()), caret.column());
        if (visual < editor.scrollLeft) {
            editor.scrollLeft = Math.max(0, visual - 4);
        } else if (visual >= editor.scrollLeft + width - 1) {
            editor.scrollLeft = visual - width + 8;
        }
    }
}
