package am.ayb.core.text;

import java.util.ArrayList;
import java.util.List;

/**
 * The text of one file, kept as a list of lines without their line breaks.
 *
 * <p>The file's own line separator is remembered so saving never silently converts
 * CRLF files to LF or the other way round.
 */
public final class TextBuffer {

    private final List<String> lines = new ArrayList<>();
    private final String lineSeparator;

    public TextBuffer(String text) {
        this.lineSeparator = text.contains("\r\n") ? "\r\n" : "\n";
        lines.addAll(splitLines(text));
    }

    public String lineSeparator() {
        return lineSeparator;
    }

    public int lineCount() {
        return lines.size();
    }

    public String line(int index) {
        return lines.get(index);
    }

    public int lineLength(int index) {
        return lines.get(index).length();
    }

    public String text() {
        return String.join(lineSeparator, lines);
    }

    public TextPosition end() {
        int last = lines.size() - 1;
        return new TextPosition(last, lines.get(last).length());
    }

    /** Moves a position that may point past the end of a line or the file back inside the text. */
    public TextPosition clamp(TextPosition position) {
        int line = Math.min(position.line(), lines.size() - 1);
        int column = Math.min(position.column(), lines.get(line).length());
        return line == position.line() && column == position.column() ? position : new TextPosition(line, column);
    }

    public String text(TextRange range) {
        TextPosition start = clamp(range.start());
        TextPosition end = clamp(range.end());
        if (start.line() == end.line()) {
            return lines.get(start.line()).substring(start.column(), end.column());
        }
        StringBuilder text = new StringBuilder(lines.get(start.line()).substring(start.column()));
        for (int line = start.line() + 1; line < end.line(); line++) {
            text.append('\n').append(lines.get(line));
        }
        return text.append('\n').append(lines.get(end.line()), 0, end.column()).toString();
    }

    /**
     * Inserts text, which may contain line breaks of any style, and returns the position
     * just after the inserted text.
     */
    public TextPosition insert(TextPosition at, String text) {
        TextPosition position = clamp(at);
        List<String> inserted = splitLines(text);
        String current = lines.get(position.line());
        String before = current.substring(0, position.column());
        String after = current.substring(position.column());

        if (inserted.size() == 1) {
            lines.set(position.line(), before + inserted.getFirst() + after);
            return new TextPosition(position.line(), position.column() + inserted.getFirst().length());
        }
        lines.set(position.line(), before + inserted.getFirst());
        int line = position.line();
        for (int i = 1; i < inserted.size() - 1; i++) {
            lines.add(++line, inserted.get(i));
        }
        String last = inserted.getLast();
        lines.add(++line, last + after);
        return new TextPosition(line, last.length());
    }

    /** Removes the range and returns the removed text with {@code \n} line breaks. */
    public String delete(TextRange range) {
        TextPosition start = clamp(range.start());
        TextPosition end = clamp(range.end());
        String removed = text(new TextRange(start, end));
        String head = lines.get(start.line()).substring(0, start.column());
        String tail = lines.get(end.line()).substring(end.column());
        for (int line = end.line(); line > start.line(); line--) {
            lines.remove(line);
        }
        lines.set(start.line(), head + tail);
        return removed;
    }

    private static List<String> splitLines(String text) {
        List<String> result = new ArrayList<>();
        int lineStart = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                result.add(text.substring(lineStart, i));
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                lineStart = i + 1;
            }
        }
        result.add(text.substring(lineStart));
        return result;
    }
}
