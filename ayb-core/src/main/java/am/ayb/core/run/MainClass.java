package am.ayb.core.run;

import am.ayb.core.syntax.JavaLexer;
import am.ayb.core.syntax.TokenKind;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the runnable class in a Java source file: the top-level class named like the file
 * that declares {@code public static void main(String[] ...)} (or a Java 25 instance main).
 *
 * @param qualifiedName  e.g. {@code dev.demo.library.Main}
 * @param classLine      zero-based line of the class declaration — where the gutter shows ▶
 * @param mainLine       zero-based line of the main method — the second ▶
 */
public record MainClass(String qualifiedName, String simpleName, int classLine, int mainLine) {

    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;");
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(String\\s*(\\[\\s*]|\\.\\.\\.)\\s*\\w+)?\\s*\\)");

    public static Optional<MainClass> find(String fileName, List<String> lines) {
        if (!fileName.endsWith(".java")) {
            return Optional.empty();
        }
        String simpleName = fileName.substring(0, fileName.length() - ".java".length());
        String packageName = "";
        int classLine = -1;
        int mainLine = -1;
        JavaLexer.State state = JavaLexer.State.NORMAL;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            JavaLexer.LineTokens tokens = JavaLexer.lexLine(line, state);
            String code = withoutCommentsAndStrings(line, tokens);
            state = tokens.endState();

            Matcher pkg = PACKAGE.matcher(code);
            if (packageName.isEmpty() && pkg.find()) {
                packageName = pkg.group(1);
            }
            if (classLine < 0 && Pattern.compile("\\b(class|record|enum|interface)\\s+" + Pattern.quote(simpleName) + "\\b").matcher(code).find()) {
                classLine = i;
            }
            if (classLine >= 0 && mainLine < 0 && MAIN.matcher(code).find()) {
                mainLine = i;
            }
        }
        if (classLine < 0 || mainLine < 0) {
            return Optional.empty();
        }
        String qualified = packageName.isEmpty() ? simpleName : packageName + "." + simpleName;
        return Optional.of(new MainClass(qualified, simpleName, classLine, mainLine));
    }

    /** Blanks out comments and string literals so "main" inside them never counts. */
    private static String withoutCommentsAndStrings(String line, JavaLexer.LineTokens tokens) {
        char[] chars = line.toCharArray();
        for (JavaLexer.Token token : tokens.tokens()) {
            TokenKind kind = token.kind();
            if (kind == TokenKind.COMMENT || kind == TokenKind.JAVADOC || kind == TokenKind.STRING || kind == TokenKind.CHAR) {
                for (int i = token.start(); i < token.end(); i++) {
                    chars[i] = ' ';
                }
            }
        }
        return new String(chars);
    }
}
