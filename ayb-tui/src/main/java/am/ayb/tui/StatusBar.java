package am.ayb.tui;

import am.ayb.core.lang.ServerStatus;
import am.ayb.core.text.TextPosition;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;

import java.nio.file.Path;

/**
 * The status bar as in IntelliJ's New UI: the path of the open file on the left,
 * caret position, line endings, encoding, indentation and server state on the right.
 */
final class StatusBar {

    private static final String[] SPINNER = {"⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"};
    private static final String GAP = "   ";

    void render(Buffer buffer, Rect area, Path projectRoot, Path file, ServerStatus status,
                TextPosition caret, String lineSeparator) {
        Style base = Style.create().fg(Theme.GRAY10).bg(Theme.GRAY2);
        Draw.fill(buffer, area, base);
        int y = area.top();

        String right = rightText(caret, lineSeparator);
        String server = serverLabel(status);
        int rightWidth = Draw.width(right) + Draw.width(server) + 2;
        int pathEnd = area.right() - rightWidth - 2;

        int x = area.left() + 2;
        x = Draw.text(buffer, x, y, pathEnd, projectRoot.getFileName().toString(), base);
        if (file != null && file.startsWith(projectRoot)) {
            for (Path part : projectRoot.relativize(file)) {
                x = Draw.text(buffer, x + 1, y, pathEnd, Icons.SEPARATOR, base.fg(Theme.GRAY7)) + 1;
                x = Draw.text(buffer, x, y, pathEnd, part.toString(), base);
            }
        }

        int rx = Math.max(x + 2, area.right() - rightWidth);
        rx = Draw.text(buffer, rx, y, area.right(), right, base);
        Draw.text(buffer, rx, y, area.right(), server, base.fg(serverColor(status)));
    }

    private static String rightText(TextPosition caret, String lineSeparator) {
        if (caret == null) {
            return "";
        }
        return (caret.line() + 1) + ":" + (caret.column() + 1) + GAP
                + ("\n".equals(lineSeparator) ? "LF" : "CRLF") + GAP
                + "UTF-8" + GAP
                + "4 spaces" + GAP;
    }

    private static String serverLabel(ServerStatus status) {
        return switch (status.state()) {
            case STARTING, IMPORTING -> SPINNER[(int) (System.currentTimeMillis() / 90 % SPINNER.length)] + " "
                    + (status.message().isBlank() ? "Java server starting" : status.message());
            case READY -> Icons.CHECK + " Java";
            case ERROR -> Icons.ERROR + " " + status.message();
            case STOPPED -> "Java server off";
        };
    }

    private static Color serverColor(ServerStatus status) {
        return switch (status.state()) {
            case READY -> Theme.GREEN;
            case ERROR -> Theme.RED;
            case STARTING, IMPORTING -> Theme.GRAY10;
            case STOPPED -> Theme.GRAY7;
        };
    }
}
