package am.ayb.core.text;

/** A half-open range of text: {@code start} is included, {@code end} is not. */
public record TextRange(TextPosition start, TextPosition end) {

    public TextRange {
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("Range ends before it starts: " + start + " > " + end);
        }
    }

    public static TextRange of(int startLine, int startColumn, int endLine, int endColumn) {
        return new TextRange(new TextPosition(startLine, startColumn), new TextPosition(endLine, endColumn));
    }

    public static TextRange at(TextPosition position) {
        return new TextRange(position, position);
    }

    public boolean isEmpty() {
        return start.equals(end);
    }

    public boolean contains(TextPosition position) {
        return !position.isBefore(start) && position.isBefore(end);
    }

    public boolean touchesLine(int line) {
        return start.line() <= line && line <= end.line();
    }
}
