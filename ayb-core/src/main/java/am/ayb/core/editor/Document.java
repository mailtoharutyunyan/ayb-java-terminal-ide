package am.ayb.core.editor;

import am.ayb.core.text.TextBuffer;
import am.ayb.core.text.TextPosition;
import am.ayb.core.text.TextRange;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * An open file: its text, the caret, the selection and the undo history.
 *
 * <p>Every editing command keeps the caret and selection consistent and records one
 * undoable step. Typing runs of ordinary characters merge into a single step, the way
 * desktop editors behave.
 */
public final class Document {

    private static final String INDENT = "    ";

    private final Path file;
    private final TextBuffer buffer;
    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();

    private TextPosition caret = TextPosition.START;
    private TextPosition anchor;          // the other end of the selection, or null when nothing is selected
    private int preferredColumn = -1;     // remembered column for up/down movement through short lines
    private int version;
    private String savedText;
    private int modifiedCheckedVersion = -1;
    private boolean modified;

    /** One reversible change: {@code removed} was replaced by {@code inserted} at {@code at}. */
    private record Edit(TextPosition at, String removed, String inserted, TextPosition caretBefore, TextPosition caretAfter, boolean typing) {

        TextPosition insertedEnd() {
            return endOf(at, inserted);
        }
    }

    public Document(Path file, String text) {
        this.file = file;
        this.buffer = new TextBuffer(text);
        this.savedText = buffer.text();
    }

    public static Document open(Path file) throws IOException {
        return new Document(file, Files.readString(file, StandardCharsets.UTF_8));
    }

    public Path file() {
        return file;
    }

    public TextBuffer buffer() {
        return buffer;
    }

    public String text() {
        return buffer.text();
    }

    public TextPosition caret() {
        return caret;
    }

    public int version() {
        return version;
    }

    /** True when the text differs from the file on disk — undoing back to the saved text clears it. */
    public boolean isModified() {
        if (modifiedCheckedVersion != version) {
            modified = !buffer.text().equals(savedText);
            modifiedCheckedVersion = version;
        }
        return modified;
    }

    public void save() throws IOException {
        String text = buffer.text();
        Files.writeString(file, text, StandardCharsets.UTF_8);
        savedText = text;
        modifiedCheckedVersion = -1;
    }

    // ---- selection --------------------------------------------------------------------

    public boolean hasSelection() {
        return anchor != null && !anchor.equals(caret);
    }

    public TextRange selection() {
        if (!hasSelection()) {
            return TextRange.at(caret);
        }
        return anchor.isBefore(caret) ? new TextRange(anchor, caret) : new TextRange(caret, anchor);
    }

    public String selectedText() {
        return hasSelection() ? buffer.text(selection()) : "";
    }

    /** Places the caret, e.g. after a mouse click. Clears the selection. */
    public void moveCaretTo(TextPosition position) {
        anchor = null;
        caret = buffer.clamp(position);
        preferredColumn = -1;
    }

    /** Extends the selection to a position, e.g. while dragging the mouse or with Shift+arrows. */
    public void selectTo(TextPosition position) {
        if (anchor == null) {
            anchor = caret;
        }
        caret = buffer.clamp(position);
        preferredColumn = -1;
    }

    public void selectAll() {
        anchor = TextPosition.START;
        caret = buffer.end();
    }

    /** Selects the identifier or the run of whitespace or punctuation under a position (double-click). */
    public void selectWordAt(TextPosition position) {
        TextPosition at = buffer.clamp(position);
        String line = buffer.line(at.line());
        if (line.isEmpty()) {
            moveCaretTo(at);
            return;
        }
        int probe = Math.min(at.column(), line.length() - 1);
        CharClass kind = CharClass.of(line.charAt(probe));
        int start = probe;
        while (start > 0 && CharClass.of(line.charAt(start - 1)) == kind) {
            start--;
        }
        int end = probe + 1;
        while (end < line.length() && CharClass.of(line.charAt(end)) == kind) {
            end++;
        }
        anchor = new TextPosition(at.line(), start);
        caret = new TextPosition(at.line(), end);
    }

    // ---- caret movement ---------------------------------------------------------------

    public void left(boolean select) {
        if (!select && hasSelection()) {
            moveCaretTo(selection().start());
            return;
        }
        TextPosition target = caret.column() > 0 ? new TextPosition(caret.line(), caret.column() - 1)
                : caret.line() > 0 ? new TextPosition(caret.line() - 1, buffer.lineLength(caret.line() - 1)) : caret;
        move(target, select);
    }

    public void right(boolean select) {
        if (!select && hasSelection()) {
            moveCaretTo(selection().end());
            return;
        }
        TextPosition target = caret.column() < buffer.lineLength(caret.line()) ? new TextPosition(caret.line(), caret.column() + 1)
                : caret.line() < buffer.lineCount() - 1 ? new TextPosition(caret.line() + 1, 0) : caret;
        move(target, select);
    }

    public void wordLeft(boolean select) {
        int line = caret.line();
        int column = caret.column();
        if (column == 0) {
            left(select);
            return;
        }
        String text = buffer.line(line);
        while (column > 0 && Character.isWhitespace(text.charAt(column - 1))) {
            column--;
        }
        CharClass kind = column > 0 ? CharClass.of(text.charAt(column - 1)) : CharClass.SPACE;
        while (column > 0 && CharClass.of(text.charAt(column - 1)) == kind) {
            column--;
        }
        move(new TextPosition(line, column), select);
    }

    public void wordRight(boolean select) {
        int line = caret.line();
        String text = buffer.line(line);
        int column = caret.column();
        if (column == text.length()) {
            right(select);
            return;
        }
        CharClass kind = CharClass.of(text.charAt(column));
        while (column < text.length() && CharClass.of(text.charAt(column)) == kind) {
            column++;
        }
        while (column < text.length() && Character.isWhitespace(text.charAt(column))) {
            column++;
        }
        move(new TextPosition(line, column), select);
    }

    public void up(boolean select) {
        verticalMove(-1, select);
    }

    public void down(boolean select) {
        verticalMove(1, select);
    }

    public void pageUp(int rows, boolean select) {
        verticalMove(-rows, select);
    }

    public void pageDown(int rows, boolean select) {
        verticalMove(rows, select);
    }

    /** Home goes to the first non-blank character, and to column 0 when already there — like most IDEs. */
    public void home(boolean select) {
        String line = buffer.line(caret.line());
        int firstText = 0;
        while (firstText < line.length() && Character.isWhitespace(line.charAt(firstText))) {
            firstText++;
        }
        move(new TextPosition(caret.line(), caret.column() == firstText ? 0 : firstText), select);
    }

    public void end(boolean select) {
        move(new TextPosition(caret.line(), buffer.lineLength(caret.line())), select);
    }

    private void verticalMove(int lines, boolean select) {
        if (!select && hasSelection()) {
            anchor = null;
        }
        if (preferredColumn < 0) {
            preferredColumn = caret.column();
        }
        int line = Math.clamp(caret.line() + lines, 0, buffer.lineCount() - 1);
        int keep = preferredColumn;
        move(new TextPosition(line, Math.min(preferredColumn, buffer.lineLength(line))), select);
        preferredColumn = keep;
    }

    private void move(TextPosition target, boolean select) {
        if (select) {
            selectTo(target);
        } else {
            moveCaretTo(target);
        }
    }

    // ---- editing ----------------------------------------------------------------------

    /** Types text at the caret, replacing the selection if there is one. */
    public void type(String text) {
        boolean typing = text.length() == 1 && !hasSelection() && !Character.isWhitespace(text.charAt(0));
        replaceSelection(text, typing);
    }

    /** Enter: breaks the line and keeps the indentation, adding one level after an opening brace. */
    public void newline() {
        String line = buffer.line(caret.line());
        String indent = leadingWhitespace(line);
        String before = line.substring(0, Math.min(caret.column(), line.length())).stripTrailing();
        String after = line.substring(Math.min(caret.column(), line.length())).strip();
        if (before.endsWith("{")) {
            if (after.startsWith("}")) {
                TextPosition start = selection().start();
                replaceSelection("\n" + indent + INDENT + "\n" + indent, false);
                moveCaretTo(new TextPosition(start.line() + 1, indent.length() + INDENT.length()));
                return;
            }
            indent += INDENT;
        }
        replaceSelection("\n" + indent, false);
    }

    /** Tab: inserts spaces up to the next indent stop. */
    public void tab() {
        int column = selection().start().column();
        replaceSelection(" ".repeat(INDENT.length() - column % INDENT.length()), false);
    }

    public void backspace() {
        if (hasSelection()) {
            replaceSelection("", false);
            return;
        }
        if (caret.equals(TextPosition.START)) {
            return;
        }
        String line = buffer.line(caret.line());
        int column = caret.column();
        // In leading whitespace, Backspace removes one indent level at a time.
        if (column > 0 && line.substring(0, column).isBlank() && column % INDENT.length() == 0) {
            replace(new TextRange(new TextPosition(caret.line(), column - INDENT.length()), caret), "", false);
            return;
        }
        TextPosition start = column > 0 ? new TextPosition(caret.line(), column - 1)
                : new TextPosition(caret.line() - 1, buffer.lineLength(caret.line() - 1));
        replace(new TextRange(start, caret), "", false);
    }

    public void delete() {
        if (hasSelection()) {
            replaceSelection("", false);
            return;
        }
        if (caret.equals(buffer.end())) {
            return;
        }
        TextPosition end = caret.column() < buffer.lineLength(caret.line()) ? new TextPosition(caret.line(), caret.column() + 1)
                : new TextPosition(caret.line() + 1, 0);
        replace(new TextRange(caret, end), "", false);
    }

    /** Replaces any range, e.g. when a completion item is accepted. */
    public void replace(TextRange range, String text) {
        replace(range, text, false);
    }

    public void undo() {
        Edit edit = undo.poll();
        if (edit == null) {
            return;
        }
        buffer.delete(new TextRange(edit.at(), edit.insertedEnd()));
        buffer.insert(edit.at(), edit.removed());
        redo.push(edit);
        version++;
        moveCaretTo(edit.caretBefore());
    }

    public void redo() {
        Edit edit = redo.poll();
        if (edit == null) {
            return;
        }
        buffer.delete(new TextRange(edit.at(), endOf(edit.at(), edit.removed())));
        buffer.insert(edit.at(), edit.inserted());
        undo.push(edit);
        version++;
        moveCaretTo(edit.caretAfter());
    }

    private void replaceSelection(String text, boolean typing) {
        replace(selection(), text, typing);
    }

    private void replace(TextRange range, String text, boolean typing) {
        TextPosition caretBefore = caret;
        String removed = buffer.delete(range);
        TextPosition end = buffer.insert(range.start(), text);
        anchor = null;
        caret = end;
        preferredColumn = -1;
        version++;
        redo.clear();

        Edit edit = new Edit(range.start(), removed, text, caretBefore, end, typing);
        Edit previous = undo.peek();
        if (typing && previous != null && previous.typing() && previous.removed().isEmpty() && previous.insertedEnd().equals(range.start())) {
            undo.pop();
            edit = new Edit(previous.at(), "", previous.inserted() + text, previous.caretBefore(), end, true);
        }
        undo.push(edit);
    }

    private static TextPosition endOf(TextPosition start, String text) {
        int breaks = 0;
        int lastBreak = -1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                breaks++;
                lastBreak = i;
            }
        }
        return breaks == 0 ? new TextPosition(start.line(), start.column() + text.length())
                : new TextPosition(start.line() + breaks, text.length() - lastBreak - 1);
    }

    private static String leadingWhitespace(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
            i++;
        }
        return line.substring(0, i);
    }

    private enum CharClass {
        WORD, SPACE, PUNCTUATION;

        static CharClass of(char c) {
            if (Character.isJavaIdentifierPart(c)) {
                return WORD;
            }
            return Character.isWhitespace(c) ? SPACE : PUNCTUATION;
        }
    }
}
