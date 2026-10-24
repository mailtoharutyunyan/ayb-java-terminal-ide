package am.ayb.tui;

import am.ayb.core.lang.CompletionItem;
import am.ayb.core.lang.Diagnostic;
import am.ayb.core.lang.Symbol;
import am.ayb.core.project.FileKind;
import am.ayb.core.project.ProjectNode;
import dev.tamboui.style.Color;

/**
 * Icons are Nerd Font glyphs (Material Design and Codicons sets, codepoints from Nerd Fonts 3.5).
 * Each one occupies a single terminal cell and is always followed by a space.
 */
public final class Icons {

    public record Icon(String glyph, Color color) {
    }

    private static String glyph(int codePoint) {
        return Character.toString(codePoint);
    }

    // Tool buttons and chrome.
    public static final String PROJECT = glyph(0xF024B);      // md-folder
    public static final String STRUCTURE = glyph(0xEA91);     // cod-symbol_structure
    public static final String SEARCH = glyph(0xEA6D);        // cod-search
    public static final String PROBLEMS = glyph(0xEA6C);      // cod-warning
    public static final String BRANCH = glyph(0xEC6F);        // cod-git_branch
    public static final String CLOSE = glyph(0xEA76);         // cod-close
    public static final String CHEVRON_RIGHT = glyph(0xEAB6); // cod-chevron_right
    public static final String CHEVRON_DOWN = glyph(0xEAB4);  // cod-chevron_down
    public static final String CHEVRON_UP = glyph(0xEAB7);    // cod-chevron_up
    public static final String ERROR = glyph(0xEA87);         // cod-error
    public static final String WARNING = glyph(0xEA6C);       // cod-warning
    public static final String INFO = glyph(0xEA74);          // cod-info
    public static final String CHECK = glyph(0xEAB2);         // cod-check
    public static final String LOCATE = glyph(0xEBF8);        // cod-target
    public static final String COLLAPSE_ALL = glyph(0xEAC5);  // cod-collapse_all
    public static final String HIDE = glyph(0xEABA);          // cod-chrome_minimize
    public static final String RUN = glyph(0xF040A);          // md-play
    public static final String RERUN = glyph(0xEBC0);         // cod-debug_rerun
    public static final String STOP = glyph(0xF04DB);         // md-stop
    public static final String MODIFIED = "●";
    public static final String SEPARATOR = "›";

    private static final String FOLDER = glyph(0xF024B);      // md-folder
    private static final String FOLDER_OPEN = glyph(0xF0770); // md-folder_open

    private Icons() {
    }

    public static Icon folder(ProjectNode.Role role, boolean open) {
        String glyph = open ? FOLDER_OPEN : FOLDER;
        return switch (role) {
            case PROJECT_ROOT -> new Icon(glyph, Theme.GRAY10);
            case SOURCE_ROOT -> new Icon(glyph, Theme.BLUE_ICON);
            case TEST_ROOT -> new Icon(glyph, Theme.GREEN);
            case RESOURCES_ROOT, TEST_RESOURCES_ROOT -> new Icon(glyph(0xF0C82), Theme.YELLOW); // md-folder_text
            default -> new Icon(glyph, Theme.GRAY8);
        };
    }

    public static Icon file(FileKind kind) {
        return switch (kind) {
            case JAVA -> new Icon(glyph(0xF0BF2), Theme.BLUE_ICON);          // md-alpha_c_circle
            case KOTLIN -> new Icon(glyph(0xF1219), Theme.PURPLE);
            case GROOVY, GRADLE_BUILD -> new Icon(glyph(0xF07C6), Theme.TEAL); // md-elephant
            case MAVEN_POM -> new Icon(glyph(0xF0C10), Theme.BLUE_ICON);      // md-alpha_m_circle
            case SPRING_CONFIG -> new Icon(glyph(0xF032A), Theme.GREEN);      // md-leaf
            case XML -> new Icon(glyph(0xF05C0), Theme.ORANGE);
            case YAML -> new Icon(glyph(0xF0493), Theme.GRAY8);               // md-cog
            case PROPERTIES -> new Icon(glyph(0xF0493), Theme.GRAY8);
            case JSON -> new Icon(glyph(0xF0626), Theme.YELLOW);
            case MARKDOWN -> new Icon(glyph(0xF0354), Theme.GRAY10);
            case HTML -> new Icon(glyph(0xF031D), Theme.ORANGE);
            case CSS -> new Icon(glyph(0xF031C), Theme.BLUE_ICON);
            case JAVASCRIPT -> new Icon(glyph(0xF031E), Theme.YELLOW);
            case TYPESCRIPT -> new Icon(glyph(0xF06E6), Theme.BLUE_ICON);
            case PYTHON -> new Icon(glyph(0xF0320), Theme.BLUE_ICON);
            case SQL -> new Icon(glyph(0xF01BC), Theme.YELLOW);
            case SHELL -> new Icon(glyph(0xF018D), Theme.GRAY8);
            case DOCKERFILE -> new Icon(glyph(0xF0868), Theme.BLUE_ICON);
            case GIT_CONFIG -> new Icon(glyph(0xF02A2), Theme.ORANGE);
            case IMAGE -> new Icon(glyph(0xF02E9), Theme.PURPLE);
            case ARCHIVE -> new Icon(glyph(0xF033E), Theme.GRAY8);
            case TEXT -> new Icon(glyph(0xF09ED), Theme.GRAY8);
            case OTHER -> new Icon(glyph(0xF0224), Theme.GRAY8);              // md-file_outline
        };
    }

    public static Icon completion(CompletionItem.Kind kind) {
        return switch (kind) {
            case CLASS -> new Icon(glyph(0xF0BF2), Theme.BLUE_ICON);   // C
            case INTERFACE -> new Icon(glyph(0xF0C04), Theme.GREEN);   // I
            case ENUM -> new Icon(glyph(0xF0BF8), Theme.YELLOW);       // E
            case METHOD, CONSTRUCTOR -> new Icon(glyph(0xF0C10), Theme.RED); // m
            case FIELD -> new Icon(glyph(0xF0BFB), Theme.YELLOW);      // f
            case VARIABLE -> new Icon(glyph(0xF0C2B), Theme.GRAY10);   // v
            case CONSTANT -> new Icon(glyph(0xF0BFB), Theme.PURPLE);
            case KEYWORD -> new Icon(glyph(0xF0C0A), Theme.ORANGE);    // k
            case MODULE -> new Icon(glyph(0xF0C19), Theme.GRAY10);     // p
            case SNIPPET, OTHER -> new Icon(glyph(0xF0224), Theme.GRAY8);
        };
    }

    public static Icon symbol(Symbol.Kind kind) {
        return switch (kind) {
            case CLASS -> new Icon(glyph(0xF0BF2), Theme.BLUE_ICON);
            case INTERFACE -> new Icon(glyph(0xF0C04), Theme.GREEN);
            case ENUM -> new Icon(glyph(0xF0BF8), Theme.YELLOW);
            case ANNOTATION -> new Icon(glyph(0xF0BEC), Theme.YELLOW);
            case RECORD -> new Icon(glyph(0xF0C1F), Theme.BLUE_ICON);  // R
            case METHOD, CONSTRUCTOR -> new Icon(glyph(0xF0C10), Theme.RED);
            case FIELD -> new Icon(glyph(0xF0BFB), Theme.YELLOW);
            case CONSTANT -> new Icon(glyph(0xF0BFB), Theme.PURPLE);
            case PACKAGE -> new Icon(FOLDER, Theme.GRAY8);
            case OTHER -> new Icon(glyph(0xF0224), Theme.GRAY8);
        };
    }

    public static Icon severity(Diagnostic.Severity severity) {
        return switch (severity) {
            case ERROR -> new Icon(ERROR, Theme.RED);
            case WARNING -> new Icon(WARNING, Theme.YELLOW);
            case INFO, HINT -> new Icon(INFO, Theme.BLUE_ICON);
        };
    }
}
