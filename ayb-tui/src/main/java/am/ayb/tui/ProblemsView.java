package am.ayb.tui;

import am.ayb.core.lang.Diagnostic;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The bottom Problems tool window, grouped by file like IntelliJ's. */
final class ProblemsView {

    record Problem(Path file, Diagnostic diagnostic) {
    }

    /** A row is either a file heading or one problem in that file. */
    private record Row(Path file, Problem problem) {
    }

    enum Action { HIDE }

    private final Path projectRoot;
    private final HeaderActions actions = new HeaderActions();
    private List<Problem> problems = List.of();
    private List<Row> rows = List.of();
    private int selected;
    private int scroll;
    private Rect listArea = Rect.ZERO;

    ProblemsView(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    void update(Map<Path, List<Diagnostic>> byFile) {
        List<Problem> all = new ArrayList<>();
        byFile.forEach((file, list) -> list.forEach(d -> all.add(new Problem(file, d))));
        all.sort(Comparator.comparing((Problem p) -> p.file().toString())
                .thenComparing(p -> p.diagnostic().severity())
                .thenComparing(p -> p.diagnostic().range().start()));
        problems = all;
        List<Row> flat = new ArrayList<>();
        Path current = null;
        for (Problem problem : all) {
            if (!problem.file().equals(current)) {
                current = problem.file();
                flat.add(new Row(current, null));
            }
            flat.add(new Row(current, problem));
        }
        rows = flat;
        selected = Math.clamp(selected, 0, Math.max(0, rows.size() - 1));
    }

    long count(Diagnostic.Severity severity) {
        return problems.stream().filter(p -> p.diagnostic().severity() == severity).count();
    }

    Optional<Problem> selectedProblem() {
        return rows.isEmpty() ? Optional.empty() : Optional.ofNullable(rows.get(selected).problem());
    }

    void moveSelection(int delta) {
        if (!rows.isEmpty()) {
            selected = Math.clamp(selected + delta, 0, rows.size() - 1);
        }
    }

    void scrollBy(int lines) {
        scroll = Math.clamp(scroll + lines, 0, Math.max(0, rows.size() - listArea.height()));
    }

    Optional<Problem> click(int x, int y) {
        int index = scroll + (y - listArea.top());
        if (!listArea.contains(x, y) || index >= rows.size()) {
            return Optional.empty();
        }
        selected = index;
        return Optional.ofNullable(rows.get(index).problem());
    }

    Optional<Action> headerAction(int x, int y) {
        return actions.at(x, y).map(Action::valueOf);
    }

    void render(Buffer buffer, Rect area, boolean focused) {
        Draw.fill(buffer, area, Theme.PANEL);
        Draw.horizontalLine(buffer, area.left(), area.right(), area.top(), Style.create().fg(Theme.GRAY1).bg(Theme.GRAY2));

        // Header: the tool window name, then its single tab, underlined like an editor tab.
        int y = area.top() + 1;
        int x = Draw.text(buffer, area.left() + 2, y, area.right(), "Problems", Theme.PANEL_TITLE) + 3;
        int tabStart = x;
        x = Draw.text(buffer, x, y, area.right(), "Project errors", Style.create().fg(Theme.GRAY12).bg(Theme.GRAY2));
        long count = problems.size();
        x = Draw.text(buffer, x + 1, y, area.right(), String.valueOf(count), Style.create().fg(Theme.GRAY7).bg(Theme.GRAY2));
        for (int ux = tabStart; ux < x; ux++) {
            buffer.set(ux, y + 1, new Cell("━", Style.create().fg(Theme.BLUE).bg(Theme.GRAY2)));
        }
        actions.layout(area.right() - 2, y, List.of(new HeaderActions.Button(Action.HIDE.name(), Icons.HIDE)));
        actions.render(buffer);

        listArea = new Rect(area.left(), y + 2, area.width(), Math.max(0, area.height() - 3));
        if (rows.isEmpty()) {
            Draw.text(buffer, area.left() + 4, listArea.top(), area.right(), "No problems in the open files.", Theme.MUTED);
            return;
        }
        if (selected < scroll) {
            scroll = selected;
        } else if (selected >= scroll + listArea.height()) {
            scroll = selected - listArea.height() + 1;
        }
        for (int line = 0; line < listArea.height(); line++) {
            int index = scroll + line;
            if (index >= rows.size()) {
                break;
            }
            renderRow(buffer, area, listArea.top() + line, rows.get(index), index == selected, focused);
        }
    }

    private void renderRow(Buffer buffer, Rect area, int y, Row row, boolean isSelected, boolean focused) {
        Style style = isSelected ? Style.create().fg(Theme.GRAY12).bg(Theme.selection(focused)) : Theme.PANEL;
        Draw.fill(buffer, new Rect(area.left(), y, area.width(), 1), style);
        if (row.problem() == null) {
            int x = Draw.text(buffer, area.left() + 2, y, area.right(), Icons.CHEVRON_DOWN, style.fg(Theme.GRAY7)) + 1;
            Icons.Icon icon = Icons.file(am.ayb.core.project.FileKind.of(row.file().getFileName().toString()));
            x = Draw.text(buffer, x, y, area.right(), icon.glyph(), style.fg(icon.color())) + 1;
            x = Draw.text(buffer, x, y, area.right(), row.file().getFileName().toString(), style.fg(Theme.GRAY12));
            Path parent = projectRoot.relativize(row.file()).getParent();
            long inFile = problems.stream().filter(p -> p.file().equals(row.file())).count();
            String detail = (parent == null ? "" : parent + "  ") + inFile + (inFile == 1 ? " problem" : " problems");
            Draw.ellipsized(buffer, x + 2, y, area.right() - 1, detail, style.fg(Theme.GRAY7));
            return;
        }
        Diagnostic d = row.problem().diagnostic();
        Icons.Icon icon = Icons.severity(d.severity());
        int x = Draw.text(buffer, area.left() + 6, y, area.right(), icon.glyph(), style.fg(icon.color())) + 1;
        x = Draw.ellipsized(buffer, x, y, area.right() - 10, d.message().replace('\n', ' '), style);
        Draw.text(buffer, x + 2, y, area.right(), ":" + (d.range().start().line() + 1), style.fg(Theme.GRAY7));
    }
}
