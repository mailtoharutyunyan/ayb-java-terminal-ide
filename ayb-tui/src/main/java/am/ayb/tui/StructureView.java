package am.ayb.tui;

import am.ayb.core.lang.OutlineNode;
import am.ayb.core.text.TextPosition;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The Structure tool window: classes and members of the active file. */
final class StructureView {

    private record Row(OutlineNode node, int depth) {
    }

    enum Action { HIDE }

    private final HeaderActions actions = new HeaderActions();
    private List<Row> rows = List.of();
    private int selected = -1;
    private int scroll;
    private Rect listArea = Rect.ZERO;

    void show(List<OutlineNode> outline) {
        List<Row> flat = new ArrayList<>();
        // IntelliJ's Structure view starts at the top-level types; the package line is not a member.
        flatten(outline.stream().filter(n -> n.kind() != am.ayb.core.lang.Symbol.Kind.PACKAGE).toList(), 0, flat);
        rows = flat;
        selected = Math.min(selected, rows.size() - 1);
    }

    private static void flatten(List<OutlineNode> nodes, int depth, List<Row> into) {
        for (OutlineNode node : nodes) {
            into.add(new Row(node, depth));
            flatten(node.children(), depth + 1, into);
        }
    }

    /** Highlights the innermost element around the caret, so the panel follows the editor. */
    void follow(TextPosition caret) {
        int best = -1;
        for (int i = 0; i < rows.size(); i++) {
            OutlineNode node = rows.get(i).node();
            if (node.range().contains(caret) || node.range().end().equals(caret)) {
                best = i;
            }
        }
        selected = best;
    }

    void moveSelection(int delta) {
        if (!rows.isEmpty()) {
            selected = Math.clamp(selected + delta, 0, rows.size() - 1);
        }
    }

    Optional<OutlineNode> selectedNode() {
        return selected < 0 || selected >= rows.size() ? Optional.empty() : Optional.of(rows.get(selected).node());
    }

    Optional<OutlineNode> click(int x, int y) {
        int index = scroll + (y - listArea.top());
        if (!listArea.contains(x, y) || index >= rows.size()) {
            return Optional.empty();
        }
        selected = index;
        return Optional.of(rows.get(index).node());
    }

    Optional<Action> headerAction(int x, int y) {
        return actions.at(x, y).map(Action::valueOf);
    }

    void scrollBy(int lines) {
        scroll = Math.clamp(scroll + lines, 0, Math.max(0, rows.size() - listArea.height()));
    }

    void render(Buffer buffer, Rect area, boolean focused, boolean hasEditor) {
        Draw.fill(buffer, area, Theme.PANEL);
        Draw.text(buffer, area.left() + 2, area.top(), area.right(), "Structure", Theme.PANEL_TITLE);
        actions.layout(area.right() - 2, area.top(), List.of(new HeaderActions.Button(Action.HIDE.name(), Icons.HIDE)));
        actions.render(buffer);

        listArea = new Rect(area.left(), area.top() + 1, area.width(), Math.max(0, area.height() - 1));
        if (rows.isEmpty()) {
            String hint = hasEditor ? "Waiting for the Java server…" : "Open a file to see its structure.";
            Draw.ellipsized(buffer, area.left() + 2, listArea.top() + 1, area.right() - 1, hint, Theme.MUTED);
            return;
        }
        if (selected >= 0 && (selected < scroll || selected >= scroll + listArea.height())) {
            scroll = Math.clamp(selected - listArea.height() / 2, 0, Math.max(0, rows.size() - listArea.height()));
        }
        for (int line = 0; line < listArea.height(); line++) {
            int index = scroll + line;
            if (index >= rows.size()) {
                break;
            }
            int y = listArea.top() + line;
            Row row = rows.get(index);
            boolean isSelected = index == selected;
            Style style = isSelected ? Style.create().fg(Theme.GRAY12).bg(Theme.selection(focused)) : Theme.PANEL;
            Draw.fill(buffer, new Rect(area.left(), y, area.width(), 1), style);
            int x = area.left() + 2 + row.depth() * 2;
            Icons.Icon icon = Icons.symbol(row.node().kind());
            x = Draw.text(buffer, x, y, area.right() - 1, icon.glyph(), style.fg(icon.color())) + 1;
            x = Draw.ellipsized(buffer, x, y, area.right() - 1, row.node().name(), style.fg(Theme.GRAY12));
            if (!row.node().detail().isBlank()) {
                String detail = row.node().detail().strip();
                Draw.ellipsized(buffer, x, y, area.right() - 1, detail.startsWith(":") ? " " + detail : ": " + detail, style.fg(Theme.GRAY7));
            }
        }
    }
}
