package am.ayb.tui;

import am.ayb.core.lang.CompletionItem;
import am.ayb.core.search.FuzzyMatcher;
import am.ayb.core.text.TextPosition;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Completion list under the caret. Items come from the language server once; typing more
 * letters filters them here without another round trip.
 */
final class CompletionPopup {

    private static final int VISIBLE_ROWS = 10;

    private final TextPosition wordStart;
    private final List<CompletionItem> items;
    private List<CompletionItem> filtered;
    private int selected;
    private int scroll;
    private Rect area = Rect.ZERO;

    CompletionPopup(TextPosition wordStart, List<CompletionItem> items, String prefix) {
        this.wordStart = wordStart;
        this.items = items;
        filter(prefix);
    }

    /** Where the word being completed starts; accepting replaces from here to the caret. */
    TextPosition wordStart() {
        return wordStart;
    }

    void filter(String prefix) {
        if (prefix.isEmpty()) {
            filtered = items;
        } else {
            FuzzyMatcher matcher = FuzzyMatcher.compile(prefix, false);
            List<FuzzyMatcher.Match> matches = new ArrayList<>();
            List<CompletionItem> kept = new ArrayList<>();
            for (CompletionItem item : items) {
                String key = filterKey(item);
                matcher.match(key).ifPresent(m -> {
                    matches.add(m);
                    kept.add(item);
                });
            }
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < kept.size(); i++) {
                order.add(i);
            }
            // Keep the server's order among equally good matches: it already ranks by relevance.
            order.sort((a, b) -> Integer.compare(matches.get(b).score() / 1000, matches.get(a).score() / 1000));
            filtered = order.stream().map(kept::get).toList();
        }
        selected = 0;
        scroll = 0;
    }

    boolean isEmpty() {
        return filtered.isEmpty();
    }

    void moveSelection(int delta) {
        if (!filtered.isEmpty()) {
            selected = Math.floorMod(selected + delta, filtered.size());
        }
    }

    Optional<CompletionItem> selectedItem() {
        return filtered.isEmpty() ? Optional.empty() : Optional.of(filtered.get(selected));
    }

    boolean contains(int x, int y) {
        return area.contains(x, y);
    }

    Optional<CompletionItem> click(int x, int y) {
        int index = scroll + (y - area.top());
        if (!area.contains(x, y) || index >= filtered.size()) {
            return Optional.empty();
        }
        selected = index;
        return Optional.of(filtered.get(index));
    }

    void render(Buffer buffer, Rect screen, int caretX, int caretY) {
        if (filtered.isEmpty()) {
            area = Rect.ZERO;
            return;
        }
        int rows = Math.min(VISIBLE_ROWS, filtered.size());
        int width = Math.min(72, Math.max(36, widest() + 6));
        int x = Math.min(caretX - 2, screen.right() - width);
        int y = caretY + 1 + rows <= screen.bottom() - 1 ? caretY + 1 : caretY - rows;
        area = new Rect(Math.max(screen.left(), x), Math.max(screen.top(), y), width, rows);

        if (selected < scroll) {
            scroll = selected;
        } else if (selected >= scroll + rows) {
            scroll = selected - rows + 1;
        }
        for (int row = 0; row < rows; row++) {
            int index = scroll + row;
            CompletionItem item = filtered.get(index);
            boolean isSelected = index == selected;
            Style style = Style.create().fg(Theme.GRAY12).bg(isSelected ? Theme.BLUE_SELECTION : Theme.GRAY2);
            int ry = area.top() + row;
            Draw.fill(buffer, new Rect(area.left(), ry, area.width(), 1), style);
            Icons.Icon icon = Icons.completion(item.kind());
            int cx = Draw.text(buffer, area.left() + 2, ry, area.right() - 1, icon.glyph(), style.fg(icon.color())) + 1;
            int detailWidth = Math.min(Draw.width(item.detail()), area.width() / 3);
            cx = Draw.ellipsized(buffer, cx, ry, area.right() - detailWidth - 2, item.label(), style);
            if (detailWidth > 0) {
                Draw.ellipsized(buffer, area.right() - detailWidth - 1, ry, area.right() - 1, item.detail(), style.fg(Theme.GRAY7));
            }
        }
    }

    private int widest() {
        int widest = 0;
        for (int i = 0; i < Math.min(filtered.size(), 40); i++) {
            CompletionItem item = filtered.get(i);
            widest = Math.max(widest, Draw.width(item.label()) + Math.min(24, Draw.width(item.detail())) + 2);
        }
        return widest;
    }

    private static String filterKey(CompletionItem item) {
        String label = item.label();
        int paren = label.indexOf('(');
        int space = label.indexOf(' ');
        int end = paren >= 0 ? paren : space >= 0 ? space : label.length();
        return label.substring(0, end);
    }
}
