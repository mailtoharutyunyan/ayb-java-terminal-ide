package am.ayb.core.syntax;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Splits Java source into coloured tokens, one line at a time.
 *
 * <p>Block comments and text blocks can span lines, so each call takes the state the
 * previous line ended in and returns the state this line ends in. That lets the editor
 * re-lex only from the first changed line downwards.
 */
public final class JavaLexer {

    public enum State { NORMAL, BLOCK_COMMENT, JAVADOC, TEXT_BLOCK }

    public record Token(int start, int end, TokenKind kind) {
    }

    public record LineTokens(List<Token> tokens, State endState) {
    }

    private static final Set<String> KEYWORDS = Set.of(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
            "volatile", "while", "true", "false", "null",
            "var", "yield", "record", "sealed", "permits", "non-sealed", "when");

    private JavaLexer() {
    }

    public static LineTokens lexLine(String line, State state) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int length = line.length();

        if (state == State.BLOCK_COMMENT || state == State.JAVADOC) {
            TokenKind kind = state == State.JAVADOC ? TokenKind.JAVADOC : TokenKind.COMMENT;
            int close = line.indexOf("*/");
            if (close < 0) {
                add(tokens, 0, length, kind);
                return new LineTokens(tokens, state);
            }
            add(tokens, 0, close + 2, kind);
            i = close + 2;
            state = State.NORMAL;
        } else if (state == State.TEXT_BLOCK) {
            int close = textBlockEnd(line, 0);
            if (close < 0) {
                add(tokens, 0, length, TokenKind.STRING);
                return new LineTokens(tokens, state);
            }
            add(tokens, 0, close, TokenKind.STRING);
            i = close;
            state = State.NORMAL;
        }

        while (i < length) {
            char c = line.charAt(i);

            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (line.startsWith("//", i)) {
                add(tokens, i, length, TokenKind.COMMENT);
                break;
            }
            if (line.startsWith("/*", i)) {
                boolean javadoc = line.startsWith("/**", i) && !line.startsWith("/**/", i);
                TokenKind kind = javadoc ? TokenKind.JAVADOC : TokenKind.COMMENT;
                int close = line.indexOf("*/", i + 2);
                if (close < 0) {
                    add(tokens, i, length, kind);
                    return new LineTokens(tokens, javadoc ? State.JAVADOC : State.BLOCK_COMMENT);
                }
                add(tokens, i, close + 2, kind);
                i = close + 2;
                continue;
            }
            if (line.startsWith("\"\"\"", i)) {
                int close = textBlockEnd(line, i + 3);
                if (close < 0) {
                    add(tokens, i, length, TokenKind.STRING);
                    return new LineTokens(tokens, State.TEXT_BLOCK);
                }
                add(tokens, i, close, TokenKind.STRING);
                i = close;
                continue;
            }
            if (c == '"' || c == '\'') {
                int end = quotedEnd(line, i + 1, c);
                add(tokens, i, end, c == '"' ? TokenKind.STRING : TokenKind.CHAR);
                i = end;
                continue;
            }
            if (c == '@' && i + 1 < length && Character.isJavaIdentifierStart(line.charAt(i + 1))) {
                int end = i + 1;
                while (end < length && (Character.isJavaIdentifierPart(line.charAt(end)) || line.charAt(end) == '.')) {
                    end++;
                }
                if (line.startsWith("interface", i + 1) && end == i + 10) {
                    add(tokens, i, end, TokenKind.KEYWORD);
                } else {
                    add(tokens, i, end, TokenKind.ANNOTATION);
                }
                i = end;
                continue;
            }
            if (Character.isDigit(c) || (c == '.' && i + 1 < length && Character.isDigit(line.charAt(i + 1)))) {
                int end = numberEnd(line, i);
                add(tokens, i, end, TokenKind.NUMBER);
                i = end;
                continue;
            }
            if (Character.isJavaIdentifierStart(c)) {
                int end = i + 1;
                while (end < length && Character.isJavaIdentifierPart(line.charAt(end))) {
                    end++;
                }
                if (line.startsWith("non-sealed", i)) {
                    end = i + "non-sealed".length();
                }
                String word = line.substring(i, end);
                add(tokens, i, end, classify(word, line, end));
                i = end;
                continue;
            }
            add(tokens, i, i + 1, "{}()[];,.".indexOf(c) >= 0 ? TokenKind.PUNCTUATION : TokenKind.OPERATOR);
            i++;
        }
        return new LineTokens(tokens, State.NORMAL);
    }

    private static TokenKind classify(String word, String line, int end) {
        if (KEYWORDS.contains(word)) {
            return TokenKind.KEYWORD;
        }
        int next = end;
        while (next < line.length() && line.charAt(next) == ' ') {
            next++;
        }
        if (next < line.length() && line.charAt(next) == '(') {
            return TokenKind.METHOD_CALL;
        }
        if (Character.isUpperCase(word.charAt(0))) {
            return word.length() > 1 && word.equals(word.toUpperCase()) ? TokenKind.CONSTANT : TokenKind.TYPE;
        }
        return TokenKind.IDENTIFIER;
    }

    /** Index just past the closing quote, honouring backslash escapes; end of line if unterminated. */
    private static int quotedEnd(String line, int from, char quote) {
        for (int i = from; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == quote) {
                return i + 1;
            }
        }
        return line.length();
    }

    /** Index just past a closing {@code """}, or -1 when the text block continues on the next line. */
    private static int textBlockEnd(String line, int from) {
        for (int i = from; i < line.length(); i++) {
            if (line.charAt(i) == '\\') {
                i++;
            } else if (line.startsWith("\"\"\"", i)) {
                return i + 3;
            }
        }
        return -1;
    }

    private static int numberEnd(String line, int from) {
        int i = from;
        if (line.startsWith("0x", i) || line.startsWith("0X", i) || line.startsWith("0b", i) || line.startsWith("0B", i)) {
            i += 2;
        }
        while (i < line.length()) {
            char c = line.charAt(i);
            boolean exponentSign = (c == '+' || c == '-') && i > from && "eEpP".indexOf(line.charAt(i - 1)) >= 0;
            if (Character.isLetterOrDigit(c) || c == '_' || c == '.' || exponentSign) {
                i++;
            } else {
                break;
            }
        }
        return i;
    }

    private static void add(List<Token> tokens, int start, int end, TokenKind kind) {
        if (end > start) {
            tokens.add(new Token(start, end, kind));
        }
    }
}
