package am.ayb.core.run;

import java.util.ArrayList;
import java.util.List;

/**
 * The text a running program printed, split into lines of styled runs. ANSI colour and
 * emphasis codes (SGR) are understood; other escape sequences are dropped, so programs that
 * colour their logs — Spring Boot's banner, for one — look the way they do in a terminal.
 */
public final class Console {

    private static final int MAX_LINES = 20_000;

    /** How a run of text looks. Colours are 0xRRGGBB, or -1 for the console's default. */
    public record Style(int foreground, int background, boolean bold, boolean dim, boolean italic, boolean underline) {

        public static final Style PLAIN = new Style(-1, -1, false, false, false, false);
    }

    /** What kind of output a run is: the program's own text, or a note Ayb adds (the command line, the exit code). */
    public enum Source { OUTPUT, SYSTEM, ERROR }

    public record Run(String text, Style style, Source source) {
    }

    public record Line(List<Run> runs) {

        public String text() {
            StringBuilder text = new StringBuilder();
            runs.forEach(run -> text.append(run.text()));
            return text.toString();
        }
    }

    private final List<Line> lines = new ArrayList<>();
    private List<Run> current = new ArrayList<>();
    private StringBuilder pendingText = new StringBuilder();
    private Style style = Style.PLAIN;
    private final StringBuilder escape = new StringBuilder();
    private boolean inEscape;
    private int dropped;

    /** Program output, possibly in pieces that split escape sequences or lines anywhere. */
    public synchronized void append(String chunk) {
        for (int i = 0; i < chunk.length(); i++) {
            char c = chunk.charAt(i);
            if (inEscape) {
                escape.append(c);
                if (escapeFinished()) {
                    applyEscape();
                    escape.setLength(0);
                    inEscape = false;
                }
            } else if (c == '\u001b') {
                flushText(Source.OUTPUT);
                inEscape = true;
                escape.append(c);
            } else if (c == '\n') {
                flushText(Source.OUTPUT);
                endLine();
            } else if (c == '\r') {
                // A bare carriage return redraws the line (progress bars); keep only the latest text.
                if (i + 1 < chunk.length() && chunk.charAt(i + 1) == '\n') {
                    continue;
                }
                pendingText.setLength(0);
                current = new ArrayList<>();
            } else if (c == '\t') {
                pendingText.append("    ");
            } else if (c >= ' ' || Character.isSurrogate(c)) {
                pendingText.append(c);
            }
        }
        flushText(Source.OUTPUT);
    }

    /** A line written by Ayb itself, such as the command line or the exit code. */
    public synchronized void system(String text, Source source) {
        if (!current.isEmpty() || !pendingText.isEmpty()) {
            flushText(Source.OUTPUT);
            endLine();
        }
        current.add(new Run(text, Style.PLAIN, source));
        endLine();
    }

    public synchronized List<Line> lines() {
        List<Line> all = new ArrayList<>(lines);
        if (!current.isEmpty()) {
            all.add(new Line(List.copyOf(current)));
        }
        return all;
    }

    public synchronized int lineCount() {
        return lines.size() + (current.isEmpty() ? 0 : 1);
    }

    /** Lines removed from the top because the console keeps at most {@value #MAX_LINES}. */
    public synchronized int droppedLines() {
        return dropped;
    }

    public synchronized void clear() {
        lines.clear();
        current = new ArrayList<>();
        pendingText = new StringBuilder();
        style = Style.PLAIN;
        dropped = 0;
    }

    private void flushText(Source source) {
        if (!pendingText.isEmpty()) {
            current.add(new Run(pendingText.toString(), style, source));
            pendingText = new StringBuilder();
        }
    }

    private void endLine() {
        lines.add(new Line(List.copyOf(current)));
        current = new ArrayList<>();
        if (lines.size() > MAX_LINES) {
            lines.removeFirst();
            dropped++;
        }
    }

    private boolean escapeFinished() {
        int length = escape.length();
        if (length < 2) {
            return false;
        }
        char kind = escape.charAt(1);
        char last = escape.charAt(length - 1);
        if (kind == '[') {
            return length > 2 && last >= '@' && last <= '~';
        }
        if (kind == ']') {   // OSC, ended by BEL or ESC \
            return last == '\u0007' || (length > 2 && last == '\\' && escape.charAt(length - 2) == '\u001b');
        }
        return true;         // two-character escapes
    }

    private void applyEscape() {
        String sequence = escape.toString();
        if (sequence.length() < 3 || sequence.charAt(1) != '[' || !sequence.endsWith("m")) {
            return;          // cursor movement, titles and the like have no meaning in a log
        }
        String body = sequence.substring(2, sequence.length() - 1);
        String[] parts = body.isEmpty() ? new String[]{"0"} : body.split("[;:]");
        int[] codes = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            codes[i] = parts[i].isEmpty() ? 0 : parse(parts[i]);
        }
        style = applySgr(style, codes);
    }

    static Style applySgr(Style style, int[] codes) {
        int fg = style.foreground();
        int bg = style.background();
        boolean bold = style.bold();
        boolean dim = style.dim();
        boolean italic = style.italic();
        boolean underline = style.underline();
        for (int i = 0; i < codes.length; i++) {
            int code = codes[i];
            switch (code) {
                case 0 -> {
                    fg = -1;
                    bg = -1;
                    bold = dim = italic = underline = false;
                }
                case 1 -> bold = true;
                case 2 -> dim = true;
                case 3 -> italic = true;
                case 4 -> underline = true;
                case 22 -> bold = dim = false;
                case 23 -> italic = false;
                case 24 -> underline = false;
                case 39 -> fg = -1;
                case 49 -> bg = -1;
                case 38, 48 -> {
                    int color = -1;
                    if (i + 2 < codes.length && codes[i + 1] == 5) {
                        color = xterm256(codes[i + 2]);
                        i += 2;
                    } else if (i + 4 < codes.length && codes[i + 1] == 2) {
                        color = (clamp(codes[i + 2]) << 16) | (clamp(codes[i + 3]) << 8) | clamp(codes[i + 4]);
                        i += 4;
                    }
                    if (code == 38) {
                        fg = color;
                    } else {
                        bg = color;
                    }
                }
                default -> {
                    if (code >= 30 && code <= 37) {
                        fg = ANSI[code - 30];
                    } else if (code >= 90 && code <= 97) {
                        fg = ANSI[code - 90 + 8];
                    } else if (code >= 40 && code <= 47) {
                        bg = ANSI[code - 40];
                    } else if (code >= 100 && code <= 107) {
                        bg = ANSI[code - 100 + 8];
                    }
                }
            }
        }
        return new Style(fg, bg, bold, dim, italic, underline);
    }

    /** The 16 ANSI colours, tuned to read well on a dark console like IntelliJ's. */
    private static final int[] ANSI = {
            0x000000, 0xF0524F, 0x5C962C, 0xA68A0D, 0x3993D4, 0xA771BF, 0x00A3A3, 0x808080,
            0x595959, 0xFF4050, 0x4FC414, 0xE5BF00, 0x1FB0FF, 0xED7EED, 0x00E5E5, 0xFFFFFF};

    private static int xterm256(int index) {
        if (index < 16) {
            return ANSI[Math.max(0, index)];
        }
        if (index < 232) {
            int i = index - 16;
            int[] steps = {0, 95, 135, 175, 215, 255};
            return (steps[i / 36] << 16) | (steps[(i / 6) % 6] << 8) | steps[i % 6];
        }
        int gray = 8 + (Math.min(index, 255) - 232) * 10;
        return (gray << 16) | (gray << 8) | gray;
    }

    private static int clamp(int value) {
        return Math.clamp(value, 0, 255);
    }

    private static int parse(String number) {
        try {
            return Integer.parseInt(number);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
