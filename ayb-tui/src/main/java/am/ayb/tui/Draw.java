package am.ayb.tui;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;
import dev.tamboui.text.CharWidth;

/** Small drawing helpers shared by the views. All of them clip to the given area. */
final class Draw {

    private Draw() {
    }

    static void fill(Buffer buffer, Rect area, Style style) {
        if (!area.isEmpty()) {
            buffer.fill(area, new Cell(" ", style));
        }
    }

    /** Writes text starting at (x, y) without crossing {@code maxX}; returns the x after the text. */
    static int text(Buffer buffer, int x, int y, int maxX, String text, Style style) {
        if (x >= maxX || text.isEmpty()) {
            return x;
        }
        String fitted = CharWidth.of(text) <= maxX - x ? text : CharWidth.substringByWidth(text, maxX - x);
        // setString returns the column after the last cell it wrote, not the number of cells.
        return buffer.setString(x, y, fitted, style);
    }

    /** Text that ends with an ellipsis when it doesn't fit. */
    static int ellipsized(Buffer buffer, int x, int y, int maxX, String text, Style style) {
        int room = maxX - x;
        if (room <= 0) {
            return x;
        }
        if (CharWidth.of(text) <= room) {
            return text(buffer, x, y, maxX, text, style);
        }
        String cut = room <= 1 ? "…" : CharWidth.substringByWidth(text, room - 1) + "…";
        return text(buffer, x, y, maxX, cut, style);
    }

    static void verticalLine(Buffer buffer, int x, int top, int bottom, Style style) {
        for (int y = top; y < bottom; y++) {
            buffer.set(x, y, new Cell("│", style));
        }
    }

    static void horizontalLine(Buffer buffer, int left, int right, int y, Style style) {
        for (int x = left; x < right; x++) {
            buffer.set(x, y, new Cell("─", style));
        }
    }

    /** A rounded box with a background, used for popups. */
    static void box(Buffer buffer, Rect area, Style border, Style inside) {
        fill(buffer, area, inside);
        int right = area.right() - 1;
        int bottom = area.bottom() - 1;
        for (int x = area.left() + 1; x < right; x++) {
            buffer.set(x, area.top(), new Cell("─", border));
            buffer.set(x, bottom, new Cell("─", border));
        }
        for (int y = area.top() + 1; y < bottom; y++) {
            buffer.set(area.left(), y, new Cell("│", border));
            buffer.set(right, y, new Cell("│", border));
        }
        buffer.set(area.left(), area.top(), new Cell("╭", border));
        buffer.set(right, area.top(), new Cell("╮", border));
        buffer.set(area.left(), bottom, new Cell("╰", border));
        buffer.set(right, bottom, new Cell("╯", border));
    }

    static int width(String text) {
        return CharWidth.of(text);
    }
}
