package am.ayb.tui;

import am.ayb.core.project.ProjectNode;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The project tree on the left: folders expand in place, files open in the editor. */
final class ProjectView {

    private record Row(ProjectNode node, int depth) {
    }

    private final ProjectNode root;
    private final String rootHint;
    private final Set<Path> expanded = new HashSet<>();
    private List<Row> rows = List.of();
    private int selected;
    private int scroll;
    private boolean followSelection = true;   // false after the wheel scrolls, until the selection moves again
    private Rect listArea = Rect.ZERO;
    private final HeaderActions actions = new HeaderActions();

    enum Action { LOCATE, COLLAPSE_ALL, HIDE }

    ProjectView(ProjectNode root, String rootHint) {
        this.root = root;
        this.rootHint = rootHint;
        expanded.add(root.path());
        rebuild();
    }

    // ---- state ----------------------------------------------------------------------

    private void rebuild() {
        List<Row> flat = new ArrayList<>();
        addRows(root, 0, flat);
        rows = flat;
        selected = Math.clamp(selected, 0, Math.max(0, rows.size() - 1));
    }

    private void addRows(ProjectNode node, int depth, List<Row> into) {
        into.add(new Row(node, depth));
        if (node.isDirectory() && expanded.contains(node.path())) {
            for (ProjectNode child : node.children()) {
                addRows(child, depth + 1, into);
            }
        }
    }

    Optional<ProjectNode> selectedNode() {
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(selected).node());
    }

    void collapseAll() {
        expanded.clear();
        expanded.add(root.path());
        selected = 0;
        scroll = 0;
        rebuild();
    }

    Optional<Action> headerAction(int x, int y) {
        return actions.at(x, y).map(Action::valueOf);
    }

    void toggle(ProjectNode node) {
        if (!node.isDirectory()) {
            return;
        }
        if (!expanded.remove(node.path())) {
            expanded.add(node.path());
        }
        rebuild();
    }

    /** Expands the folders leading to a file and selects it, e.g. when a tab becomes active. */
    void reveal(Path file) {
        for (int guard = 0; guard < 64; guard++) {
            int index = indexOf(file);
            if (index >= 0) {
                selected = index;
                followSelection = true;
                return;
            }
            boolean grew = false;
            for (Row row : rows) {
                if (row.node().isDirectory() && file.startsWith(row.node().path()) && expanded.add(row.node().path())) {
                    grew = true;
                }
            }
            if (!grew) {
                return;
            }
            rebuild();
        }
    }

    private int indexOf(Path file) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).node().path().equals(file)) {
                return i;
            }
        }
        return -1;
    }

    void moveSelection(int delta) {
        if (!rows.isEmpty()) {
            selected = Math.clamp(selected + delta, 0, rows.size() - 1);
            followSelection = true;
        }
    }

    void selectFirst() {
        selected = 0;
        followSelection = true;
    }

    void selectLast() {
        selected = Math.max(0, rows.size() - 1);
        followSelection = true;
    }

    /** Right arrow: open a closed folder, or step into an open one. */
    void expandOrEnter() {
        selectedNode().ifPresent(node -> {
            if (!node.isDirectory()) {
                return;
            }
            if (!expanded.contains(node.path())) {
                toggle(node);
            } else if (!node.children().isEmpty()) {
                moveSelection(1);
            }
        });
    }

    /** Left arrow: close an open folder, or jump to the parent folder. */
    void collapseOrLeave() {
        if (rows.isEmpty()) {
            return;
        }
        Row row = rows.get(selected);
        if (row.node().isDirectory() && expanded.contains(row.node().path()) && row.depth() > 0) {
            toggle(row.node());
            return;
        }
        for (int i = selected - 1; i >= 0; i--) {
            if (rows.get(i).depth() < row.depth()) {
                selected = i;
                followSelection = true;
                return;
            }
        }
    }

    void scrollBy(int lines) {
        scroll = Math.clamp(scroll + lines, 0, Math.max(0, rows.size() - listArea.height()));
        followSelection = false;
    }

    // ---- mouse ----------------------------------------------------------------------

    /** Selects the row under a click; returns it so the caller can open or toggle it. */
    Optional<ProjectNode> click(int x, int y) {
        if (!listArea.contains(x, y)) {
            return Optional.empty();
        }
        int index = scroll + (y - listArea.top());
        if (index >= rows.size()) {
            return Optional.empty();
        }
        selected = index;
        return Optional.of(rows.get(index).node());
    }

    /** True when the click landed on the folder's chevron, which toggles on a single click. */
    boolean isOnChevron(int x, int y) {
        int index = scroll + (y - listArea.top());
        if (!listArea.contains(x, y) || index >= rows.size() || !rows.get(index).node().isDirectory()) {
            return false;
        }
        int chevronX = listArea.left() + 2 + rows.get(index).depth() * 2;
        return x >= chevronX - 1 && x <= chevronX + 1;
    }

    boolean contains(int x, int y) {
        return listArea.contains(x, y) || (y == listArea.top() - 1 && x >= listArea.left() && x < listArea.right());
    }

    // ---- drawing --------------------------------------------------------------------

    void render(Buffer buffer, Rect area, boolean focused) {
        Draw.fill(buffer, area, Theme.PANEL);
        Draw.text(buffer, area.left() + 2, area.top(), area.right(), "Project", Theme.PANEL_TITLE);
        actions.layout(area.right() - 2, area.top(), List.of(
                new HeaderActions.Button(Action.LOCATE.name(), Icons.LOCATE),
                new HeaderActions.Button(Action.COLLAPSE_ALL.name(), Icons.COLLAPSE_ALL),
                new HeaderActions.Button(Action.HIDE.name(), Icons.HIDE)));
        actions.render(buffer);

        listArea = new Rect(area.left(), area.top() + 1, area.width(), Math.max(0, area.height() - 1));
        if (followSelection) {
            keepSelectionVisible();
        }

        for (int line = 0; line < listArea.height(); line++) {
            int index = scroll + line;
            if (index >= rows.size()) {
                break;
            }
            int y = listArea.top() + line;
            Row row = rows.get(index);
            boolean isSelected = index == selected;
            Style rowStyle = isSelected ? Style.create().fg(Theme.GRAY12).bg(Theme.selection(focused)) : Theme.PANEL;
            Draw.fill(buffer, new Rect(listArea.left(), y, listArea.width(), 1), rowStyle);
            drawRow(buffer, row, y, rowStyle, isSelected);
        }
    }

    private void drawRow(Buffer buffer, Row row, int y, Style rowStyle, boolean isSelected) {
        ProjectNode node = row.node();
        int x = listArea.left() + 2 + row.depth() * 2;
        int maxX = listArea.right() - 1;
        Style dim = rowStyle.fg(Theme.GRAY7);

        if (node.isDirectory()) {
            boolean open = expanded.contains(node.path());
            x = Draw.text(buffer, x, y, maxX, open ? Icons.CHEVRON_DOWN : Icons.CHEVRON_RIGHT, dim) + 1;
            Icons.Icon icon = Icons.folder(node.role(), open);
            x = Draw.text(buffer, x, y, maxX, icon.glyph(), rowStyle.fg(icon.color())) + 1;
        } else {
            x += 2;
            Icons.Icon icon = Icons.file(node.fileKind());
            x = Draw.text(buffer, x, y, maxX, icon.glyph(), rowStyle.fg(icon.color())) + 1;
        }

        Style labelStyle = node.role() == ProjectNode.Role.PROJECT_ROOT ? rowStyle.fg(Theme.GRAY12).bold() : rowStyle.fg(Theme.GRAY12);
        x = Draw.ellipsized(buffer, x, y, maxX, node.label(), labelStyle);
        if (node.role() == ProjectNode.Role.PROJECT_ROOT) {
            Draw.ellipsized(buffer, x + 2, y, maxX, rootHint, dim);
        }
    }

    private void keepSelectionVisible() {
        int height = listArea.height();
        if (height <= 0) {
            return;
        }
        if (selected < scroll) {
            scroll = selected;
        } else if (selected >= scroll + height) {
            scroll = selected - height + 1;
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - height));
    }
}
