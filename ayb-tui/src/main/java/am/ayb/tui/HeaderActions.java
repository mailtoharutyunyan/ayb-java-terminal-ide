package am.ayb.tui;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.style.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The small icon buttons on the right of a tool window header (locate, collapse, hide…). */
final class HeaderActions {

    record Button(String id, String glyph) {
    }

    private record Placed(Button button, int x, int y) {
    }

    private final List<Placed> placed = new ArrayList<>();

    /** Lays buttons out right to left so the last one sits at {@code rightX}. */
    void layout(int rightX, int y, List<Button> buttons) {
        placed.clear();
        int x = rightX - (buttons.size() - 1) * 3;
        for (Button button : buttons) {
            placed.add(new Placed(button, x, y));
            x += 3;
        }
    }

    void render(Buffer buffer) {
        for (Placed p : placed) {
            buffer.set(p.x(), p.y(), new Cell(p.button().glyph(), Style.create().fg(Theme.GRAY8).bg(Theme.GRAY2)));
        }
    }

    Optional<String> at(int x, int y) {
        for (Placed p : placed) {
            if (y == p.y() && x >= p.x() - 1 && x <= p.x() + 1) {
                return Optional.of(p.button().id());
            }
        }
        return Optional.empty();
    }
}
