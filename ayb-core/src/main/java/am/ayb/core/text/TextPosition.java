package am.ayb.core.text;

/**
 * A zero-based line and column inside a document. Columns count UTF-16 code units,
 * which is what Java strings and the Language Server Protocol both use.
 */
public record TextPosition(int line, int column) implements Comparable<TextPosition> {

    public static final TextPosition START = new TextPosition(0, 0);

    public TextPosition {
        if (line < 0 || column < 0) {
            throw new IllegalArgumentException("Negative position: " + line + ":" + column);
        }
    }

    @Override
    public int compareTo(TextPosition other) {
        return line != other.line ? Integer.compare(line, other.line) : Integer.compare(column, other.column);
    }

    public boolean isBefore(TextPosition other) {
        return compareTo(other) < 0;
    }

    @Override
    public String toString() {
        return (line + 1) + ":" + (column + 1);
    }
}
