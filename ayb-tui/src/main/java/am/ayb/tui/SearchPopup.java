package am.ayb.tui;

import am.ayb.core.lang.Symbol;
import am.ayb.core.project.FileKind;
import am.ayb.core.search.FuzzyMatcher;
import am.ayb.core.text.TextPosition;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** "Search everywhere": one box that finds files by name and classes by name. */
final class SearchPopup {

    /** A result row. {@code position} is where to put the caret when it is opened. */
    record Entry(String name, String detail, Icons.Icon icon, Path file, TextPosition position, FuzzyMatcher.Match match) {
    }

    private static final int MAX_FILES = 60;
    private static final int MAX_SYMBOLS = 20;

    enum Tab { ALL("All"), CLASSES("Classes"), FILES("Files");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private Tab tab = Tab.ALL;
    private final java.util.List<int[]> tabSpans = new ArrayList<>();
    private final Path root;
    private List<Path> files;
    private final StringBuilder query = new StringBuilder();
    private List<Entry> symbolEntries = List.of();
    private List<Entry> entries = List.of();
    private int selected;
    private int scroll;
    private Rect area = Rect.ZERO;
    private Rect listArea = Rect.ZERO;

    SearchPopup(Path root, List<Path> files) {
        this.root = root;
        this.files = files;
        refresh();
    }

    /** The project index finishes in the background; an open popup picks it up when it arrives. */
    void filesIndexed(List<Path> indexed) {
        files = indexed;
        refresh();
    }

    String query() {
        return query.toString();
    }

    void type(String text) {
        query.append(text);
        symbolEntries = List.of();
        refresh();
    }

    void backspace() {
        if (!query.isEmpty()) {
            query.setLength(query.offsetByCodePoints(query.length(), -1));
            symbolEntries = List.of();
            refresh();
        }
    }

    /** Workspace symbols arrive later from the language server; they are only kept if the query is unchanged. */
    void symbolsArrived(String forQuery, List<Symbol> symbols) {
        if (!forQuery.equals(query.toString())) {
            return;
        }
        FuzzyMatcher matcher = FuzzyMatcher.compile(forQuery, true);
        List<Entry> found = new ArrayList<>();
        for (Symbol symbol : symbols) {
            boolean typeLike = switch (symbol.kind()) {
                case CLASS, INTERFACE, ENUM, ANNOTATION, RECORD -> true;
                default -> false;
            };
            if (!typeLike || symbol.location() == null || symbol.location().file() == null) {
                continue;
            }
            matcher.match(symbol.name()).ifPresent(match -> found.add(new Entry(symbol.name(), symbol.container(),
                    Icons.symbol(symbol.kind()), symbol.location().file(),
                    symbol.location().range() == null ? TextPosition.START : symbol.location().range().start(), match)));
        }
        found.sort((a, b) -> matcher.ranking().compare(a.match(), b.match()));
        symbolEntries = found.stream().limit(MAX_SYMBOLS).toList();
        refresh();
    }

    private void refresh() {
        String text = query.toString();
        List<Entry> result = new ArrayList<>(tab == Tab.FILES ? List.of() : symbolEntries);
        if (tab == Tab.CLASSES) {
            entries = result;
            selected = 0;
            scroll = 0;
            return;
        }
        if (text.isBlank()) {
            files.stream().limit(MAX_FILES).forEach(file -> result.add(fileEntry(file, null)));
        } else {
            FuzzyMatcher matcher = FuzzyMatcher.compile(text, true);
            List<FuzzyMatcher.Match> matches = new ArrayList<>();
            List<Path> matchedFiles = new ArrayList<>();
            for (Path file : files) {
                matcher.match(file.getFileName().toString()).ifPresent(match -> {
                    matches.add(match);
                    matchedFiles.add(file);
                });
            }
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < matches.size(); i++) {
                order.add(i);
            }
            order.sort((a, b) -> {
                int byRank = matcher.ranking().compare(matches.get(a), matches.get(b));
                return byRank != 0 ? byRank : Integer.compare(matchedFiles.get(a).getNameCount(), matchedFiles.get(b).getNameCount());
            });
            for (int i = 0; i < Math.min(MAX_FILES, order.size()); i++) {
                int index = order.get(i);
                result.add(fileEntry(matchedFiles.get(index), matches.get(index)));
            }
        }
        entries = result;
        selected = 0;
        scroll = 0;
    }

    private Entry fileEntry(Path relative, FuzzyMatcher.Match match) {
        Path parent = relative.getParent();
        Icons.Icon icon = Icons.file(FileKind.of(relative.getFileName().toString()));
        return new Entry(relative.getFileName().toString(), parent == null ? "" : parent.toString(), icon,
                root.resolve(relative), TextPosition.START, match);
    }

    void nextTab() {
        tab = Tab.values()[(tab.ordinal() + 1) % Tab.values().length];
        refresh();
    }

    /** Selects the tab under a click; returns true if one was hit. */
    boolean clickTab(int x, int y) {
        for (int i = 0; i < tabSpans.size(); i++) {
            int[] span = tabSpans.get(i);
            if (y == span[2] && x >= span[0] && x < span[1]) {
                tab = Tab.values()[i];
                refresh();
                return true;
            }
        }
        return false;
    }

    void moveSelection(int delta) {
        if (!entries.isEmpty()) {
            selected = Math.clamp(selected + delta, 0, entries.size() - 1);
        }
    }

    Optional<Entry> selectedEntry() {
        return entries.isEmpty() ? Optional.empty() : Optional.of(entries.get(selected));
    }

    boolean contains(int x, int y) {
        return area.contains(x, y);
    }

    Optional<Entry> click(int x, int y) {
        int index = scroll + (y - listArea.top());
        if (!listArea.contains(x, y) || index >= entries.size()) {
            return Optional.empty();
        }
        selected = index;
        return Optional.of(entries.get(index));
    }

    void scrollBy(int lines) {
        moveSelection(lines);
    }

    /** Draws the popup centred near the top of the screen and returns where the text cursor goes. */
    int[] render(Buffer buffer, Rect screen) {
        int width = Math.clamp(screen.width() * 11 / 20, Math.min(56, screen.width() - 2), Math.min(110, screen.width() - 2));
        int height = Math.clamp(screen.height() * 11 / 20, Math.min(10, screen.height() - 2), Math.min(28, screen.height() - 2));
        area = new Rect(screen.left() + (screen.width() - width) / 2, screen.top() + Math.max(2, screen.height() / 8), width, height);
        Style inside = Style.create().fg(Theme.GRAY12).bg(Theme.GRAY2);
        Draw.box(buffer, area, Style.create().fg(Theme.GRAY4).bg(Theme.GRAY2), inside);

        int left = area.left() + 2;
        int right = area.right() - 2;

        // Tabs.
        int y = area.top() + 1;
        tabSpans.clear();
        int x = left;
        for (Tab t : Tab.values()) {
            boolean on = t == tab;
            Style style = on ? Style.create().fg(Theme.WHITE).bg(Theme.BLUE_SELECTION) : inside.fg(Theme.GRAY10);
            int start = x;
            x = Draw.text(buffer, x, y, right, " " + t.label + " ", style);
            tabSpans.add(new int[]{start, x, y});
            x += 1;
        }
        Draw.text(buffer, Math.max(x + 2, right - 24), y, right, "Tab to switch", inside.fg(Theme.GRAY7));

        // Search field.
        y += 2;
        x = Draw.text(buffer, left, y, right, Icons.SEARCH, inside.fg(Theme.GRAY8)) + 1;
        int cursorX = x;
        if (query.isEmpty()) {
            Draw.text(buffer, x, y, right, "Type to search", inside.fg(Theme.GRAY7));
        } else {
            cursorX = Draw.text(buffer, x, y, right, query.toString(), inside);
        }
        Draw.horizontalLine(buffer, area.left() + 1, area.right() - 1, y + 1, Style.create().fg(Theme.GRAY3).bg(Theme.GRAY2));

        listArea = new Rect(area.left() + 1, y + 2, area.width() - 2, area.height() - (y + 2 - area.top()) - 1);
        if (entries.isEmpty()) {
            String message = tab == Tab.CLASSES && query.toString().strip().length() < 2 ? "Type at least two letters to find classes"
                    : "Nothing found";
            Draw.text(buffer, left, listArea.top(), right, message, inside.fg(Theme.GRAY7));
            return new int[]{cursorX, y};
        }
        if (selected < scroll) {
            scroll = selected;
        } else if (selected >= scroll + listArea.height()) {
            scroll = selected - listArea.height() + 1;
        }
        for (int row = 0; row < listArea.height(); row++) {
            int index = scroll + row;
            if (index >= entries.size()) {
                break;
            }
            renderEntry(buffer, entries.get(index), listArea.top() + row, index == selected);
        }
        return new int[]{cursorX, y};
    }

    private void renderEntry(Buffer buffer, Entry entry, int y, boolean isSelected) {
        Style row = Style.create().fg(Theme.GRAY12).bg(isSelected ? Theme.BLUE_SELECTION : Theme.GRAY2);
        Draw.fill(buffer, new Rect(listArea.left(), y, listArea.width(), 1), row);
        int right = listArea.right() - 2;
        int detailWidth = Math.min(Draw.width(entry.detail()), listArea.width() / 2);
        int x = Draw.text(buffer, listArea.left() + 2, y, right, entry.icon().glyph(), row.fg(entry.icon().color())) + 1;
        String name = entry.name();
        for (int i = 0; i < name.length() && x < right - detailWidth - 2; i++) {
            boolean hit = entry.match() != null && entry.match().isMatched(i);
            Style style = hit ? row.fg(Theme.WHITE).bold().underlined() : row;
            x = Draw.text(buffer, x, y, right, String.valueOf(name.charAt(i)), style);
        }
        if (detailWidth > 0) {
            Draw.ellipsized(buffer, right - detailWidth, y, right, entry.detail(), row.fg(Theme.GRAY7));
        }
    }
}
