package am.ayb.tui;

import am.ayb.core.syntax.TokenKind;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;

/**
 * Ayb's dark theme. It follows the IntelliJ IDEA New UI dark palette (a scale of greys from
 * #1E1F22 to #DFE1E5 with a #3574F0 accent) so the screen reads like the IDE people already know.
 */
public final class Theme {

    // Grey scale, darkest first.
    public static final Color GRAY1 = Color.hex("#1E1F22");   // editor and tab strip
    public static final Color GRAY2 = Color.hex("#2B2D30");   // tool windows, toolbar, status bar
    public static final Color GRAY3 = Color.hex("#393B40");   // borders, hovered rows, popups
    public static final Color GRAY4 = Color.hex("#43454A");   // inactive selection
    public static final Color GRAY5 = Color.hex("#4E5157");
    public static final Color GRAY7 = Color.hex("#6F737A");   // secondary text
    public static final Color GRAY8 = Color.hex("#868A91");   // icons, hints
    public static final Color GRAY10 = Color.hex("#B4B8BF");
    public static final Color GRAY11 = Color.hex("#CED0D6");
    public static final Color GRAY12 = Color.hex("#DFE1E5");  // primary text
    public static final Color WHITE = Color.hex("#FFFFFF");

    // Accents.
    public static final Color BLUE = Color.hex("#3574F0");    // selected tool button, active tab underline
    public static final Color BLUE_SELECTION = Color.hex("#2E436E"); // focused list selection
    public static final Color BLUE_ICON = Color.hex("#548AF7");
    public static final Color EDITOR_SELECTION = Color.hex("#214283");
    public static final Color CARET_ROW = Color.hex("#26282E");
    public static final Color LINE_NUMBER = Color.hex("#4B5059");
    public static final Color LINE_NUMBER_CURRENT = Color.hex("#A1A3AB");
    public static final Color RED = Color.hex("#F75464");
    public static final Color RED_UNDERLINE = Color.hex("#FA6675");
    public static final Color YELLOW = Color.hex("#F2C55C");
    public static final Color GREEN = Color.hex("#5FAD65");
    public static final Color ORANGE = Color.hex("#E08855");
    public static final Color PURPLE = Color.hex("#C77DBB");
    public static final Color TEAL = Color.hex("#2AACB8");

    // Text colours of the editor scheme.
    public static final Color TEXT = Color.hex("#BCBEC4");

    public static final Style EDITOR = Style.create().fg(TEXT).bg(GRAY1);
    public static final Style PANEL = Style.create().fg(GRAY12).bg(GRAY2);
    public static final Style PANEL_TITLE = Style.create().fg(GRAY12).bg(GRAY2).bold();
    public static final Style MUTED = Style.create().fg(GRAY7).bg(GRAY2);
    public static final Style BORDER = Style.create().fg(GRAY1).bg(GRAY2);

    private Theme() {
    }

    /** Selected row background: blue while the panel has focus, grey otherwise — as in IntelliJ. */
    public static Color selection(boolean focused) {
        return focused ? BLUE_SELECTION : GRAY4;
    }

    public static Style syntax(TokenKind kind) {
        Style base = Style.create().bg(GRAY1);
        return switch (kind) {
            case KEYWORD -> base.fg(Color.hex("#CF8E6D"));
            case TYPE, IDENTIFIER, OPERATOR, PUNCTUATION -> base.fg(TEXT);
            case CONSTANT -> base.fg(PURPLE).italic();
            case METHOD_CALL -> base.fg(Color.hex("#56A8F5"));
            case ANNOTATION -> base.fg(Color.hex("#B3AE60"));
            case STRING, CHAR -> base.fg(Color.hex("#6AAB73"));
            case NUMBER -> base.fg(TEAL);
            case COMMENT -> base.fg(Color.hex("#7A7E85"));
            case JAVADOC -> base.fg(Color.hex("#5F826B")).italic();
        };
    }
}
