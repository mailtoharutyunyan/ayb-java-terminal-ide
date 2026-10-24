package am.ayb.tui;

import am.ayb.core.run.Console;
import am.ayb.core.run.RunSession;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Run tool window: a tab for the configuration, Rerun and Stop on the left, and the
 * program's coloured output. File references in stack traces are links.
 */
final class RunView {

    enum Action { RERUN, STOP, HIDE }

    /** A clickable "File.java:42" in the output. */
    record Link(String fileName, int line) {
    }

    private record Hit(int x0, int x1, int y, Link link) {
    }

    private static final Pattern FILE_REFERENCE = Pattern.compile("\\(([\\w$]+\\.(?:java|kt)):(\\d+)\\)");

    private final HeaderActions header = new HeaderActions();
    private final List<Hit> links = new ArrayList<>();
    private Rect rerunButton = Rect.ZERO;
    private Rect stopButton = Rect.ZERO;
    private Rect consoleArea = Rect.ZERO;
    private int scroll;                 // first visible line
    private boolean followOutput = true;

    Optional<Action> actionAt(int x, int y) {
        if (rerunButton.contains(x, y)) {
            return Optional.of(Action.RERUN);
        }
        if (stopButton.contains(x, y)) {
            return Optional.of(Action.STOP);
        }
        return header.at(x, y).map(Action::valueOf);
    }

    Optional<Link> linkAt(int x, int y) {
        return links.stream().filter(h -> h.y() == y && x >= h.x0() && x < h.x1()).map(Hit::link).findFirst();
    }

    void scrollBy(int lines, int total) {
        int max = Math.max(0, total - consoleArea.height());
        scroll = Math.clamp(scroll + lines, 0, max);
        followOutput = scroll >= max;
    }

    void followNewOutput() {
        followOutput = true;
    }

    void render(Buffer buffer, Rect area, RunSession session, boolean running, boolean focused) {
        Draw.fill(buffer, area, Theme.PANEL);
        Draw.horizontalLine(buffer, area.left(), area.right(), area.top(), Style.create().fg(Theme.GRAY1).bg(Theme.GRAY2));

        int y = area.top() + 1;
        int x = Draw.text(buffer, area.left() + 2, y, area.right(), "Run", Theme.PANEL_TITLE) + 3;
        if (session != null) {
            int tabStart = x;
            Icons.Icon icon = running ? new Icons.Icon(Icons.RUN, Theme.GREEN) : new Icons.Icon(Icons.RUN, Theme.GRAY8);
            x = Draw.text(buffer, x, y, area.right(), icon.glyph(), Style.create().fg(icon.color()).bg(Theme.GRAY2)) + 1;
            x = Draw.text(buffer, x, y, area.right(), session.name(), Style.create().fg(Theme.GRAY12).bg(Theme.GRAY2));
            for (int ux = tabStart; ux < x; ux++) {
                buffer.set(ux, y + 1, new Cell("━", Style.create().fg(Theme.BLUE).bg(Theme.GRAY2)));
            }
        }
        header.layout(area.right() - 2, y, List.of(new HeaderActions.Button(Action.HIDE.name(), Icons.HIDE)));
        header.render(buffer);

        // Left toolbar, as in IntelliJ: Rerun on top, Stop below it.
        int toolbarX = area.left() + 2;
        rerunButton = new Rect(toolbarX - 1, y + 2, 3, 1);
        stopButton = new Rect(toolbarX - 1, y + 4, 3, 1);
        buffer.set(toolbarX, y + 2, new Cell(Icons.RERUN, Style.create().fg(session != null ? Theme.GREEN : Theme.GRAY7).bg(Theme.GRAY2)));
        buffer.set(toolbarX, y + 4, new Cell(Icons.STOP, Style.create().fg(running ? Theme.RED : Theme.GRAY7).bg(Theme.GRAY2)));
        Draw.verticalLine(buffer, area.left() + 5, y + 2, area.bottom(), Style.create().fg(Theme.GRAY3).bg(Theme.GRAY2));

        consoleArea = new Rect(area.left() + 7, y + 2, Math.max(1, area.width() - 9), Math.max(0, area.bottom() - (y + 2)));
        links.clear();
        if (session == null) {
            Draw.text(buffer, consoleArea.left(), consoleArea.top(), consoleArea.right(),
                    "Press Ctrl+R or click ▶ next to a main method to run it.", Theme.MUTED);
            return;
        }
        List<Console.Line> lines = session.console().lines();
        int max = Math.max(0, lines.size() - consoleArea.height());
        if (followOutput) {
            scroll = max;
        }
        scroll = Math.clamp(scroll, 0, max);
        for (int row = 0; row < consoleArea.height(); row++) {
            int index = scroll + row;
            if (index >= lines.size()) {
                break;
            }
            renderLine(buffer, consoleArea.top() + row, lines.get(index));
        }
    }

    private void renderLine(Buffer buffer, int y, Console.Line line) {
        int x = consoleArea.left();
        int right = consoleArea.right();
        for (Console.Run run : line.runs()) {
            Style style = style(run);
            String text = run.text();
            Matcher matcher = run.source() == Console.Source.OUTPUT ? FILE_REFERENCE.matcher(text) : null;
            int from = 0;
            while (matcher != null && matcher.find()) {
                x = Draw.text(buffer, x, y, right, text.substring(from, matcher.start(1)), style);
                int linkStart = x;
                x = Draw.text(buffer, x, y, right, text.substring(matcher.start(1), matcher.end(2)),
                        style.fg(Theme.BLUE_ICON).underlined().underlineColor(Theme.BLUE_ICON));
                links.add(new Hit(linkStart, x, y, new Link(matcher.group(1), Integer.parseInt(matcher.group(2)))));
                from = matcher.end(2);
            }
            x = Draw.text(buffer, x, y, right, text.substring(from), style);
            if (x >= right) {
                return;
            }
        }
    }

    private static Style style(Console.Run run) {
        Style style = Style.create().fg(Theme.TEXT).bg(Theme.GRAY2);
        if (run.source() == Console.Source.SYSTEM) {
            return style.fg(Theme.GRAY7);
        }
        if (run.source() == Console.Source.ERROR) {
            return style.fg(Theme.RED);
        }
        Console.Style s = run.style();
        if (s.foreground() >= 0) {
            style = style.fg(rgb(s.foreground()));
        }
        if (s.background() >= 0) {
            style = style.bg(rgb(s.background()));
        }
        if (s.bold()) {
            style = style.bold();
        }
        if (s.dim()) {
            style = style.dim();
        }
        if (s.italic()) {
            style = style.italic();
        }
        if (s.underline()) {
            style = style.underlined();
        }
        return style;
    }

    private static Color rgb(int value) {
        return Color.rgb((value >> 16) & 0xFF, (value >> 8) & 0xFF, value & 0xFF);
    }
}
