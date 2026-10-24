package am.ayb.core.syntax;

import am.ayb.core.syntax.JavaLexer.LineTokens;
import am.ayb.core.syntax.JavaLexer.State;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JavaLexerTest {

    /** Renders tokens as "text:KIND" pairs, which reads better in failures than offsets. */
    private static List<String> tokens(String line, State state) {
        return JavaLexer.lexLine(line, state).tokens().stream()
                .map(t -> line.substring(t.start(), t.end()) + ":" + t.kind())
                .toList();
    }

    private static List<String> tokens(String line) {
        return tokens(line, State.NORMAL);
    }

    @Test
    void classifiesADeclaration() {
        assertThat(tokens("public static final int MAX_SIZE = 0x1F;")).containsExactly(
                "public:KEYWORD", "static:KEYWORD", "final:KEYWORD", "int:KEYWORD", "MAX_SIZE:CONSTANT",
                "=:OPERATOR", "0x1F:NUMBER", ";:PUNCTUATION");
    }

    @Test
    void recognisesAnnotationsTypesAndCalls() {
        assertThat(tokens("@SpringBootApplication")).containsExactly("@SpringBootApplication:ANNOTATION");
        assertThat(tokens("List<String> names = repo.findAll();")).containsExactly(
                "List:TYPE", "<:OPERATOR", "String:TYPE", ">:OPERATOR", "names:IDENTIFIER", "=:OPERATOR",
                "repo:IDENTIFIER", ".:PUNCTUATION", "findAll:METHOD_CALL", "(:PUNCTUATION", "):PUNCTUATION", ";:PUNCTUATION");
    }

    @Test
    void treatsAtInterfaceAsAKeyword() {
        assertThat(tokens("public @interface Marker {}")).startsWith("public:KEYWORD", "@interface:KEYWORD", "Marker:TYPE");
    }

    @Test
    void keepsEscapedQuotesInsideStringsAndChars() {
        assertThat(tokens("String s = \"say \\\"hi\\\"\"; char q = '\\'';")).contains(
                "\"say \\\"hi\\\"\":STRING", "'\\'':CHAR");
    }

    @Test
    void lineCommentRunsToEndOfLine() {
        assertThat(tokens("x++; // done \"not a string\"")).endsWith("// done \"not a string\":COMMENT");
    }

    @Test
    void blockCommentsAndJavadocCarryAcrossLines() {
        LineTokens first = JavaLexer.lexLine("int a; /** Starts", State.NORMAL);
        assertThat(first.endState()).isEqualTo(State.JAVADOC);

        LineTokens middle = JavaLexer.lexLine(" * still docs", first.endState());
        assertThat(middle.endState()).isEqualTo(State.JAVADOC);

        assertThat(tokens(" */ int b;", State.JAVADOC)).containsExactly(" */:JAVADOC", "int:KEYWORD", "b:IDENTIFIER", ";:PUNCTUATION");
    }

    @Test
    void textBlocksCarryAcrossLines() {
        LineTokens open = JavaLexer.lexLine("String json = \"\"\"", State.NORMAL);
        assertThat(open.endState()).isEqualTo(State.TEXT_BLOCK);

        assertThat(tokens("  {\"a\": 1}", State.TEXT_BLOCK)).containsExactly("  {\"a\": 1}:STRING");
        assertThat(tokens("  \"\"\";", State.TEXT_BLOCK)).containsExactly("  \"\"\":STRING", ";:PUNCTUATION");
    }

    @Test
    void readsNumberForms() {
        assertThat(tokens("1_000L 3.14f 1e-9 0b1010 .5")).containsExactly(
                "1_000L:NUMBER", "3.14f:NUMBER", "1e-9:NUMBER", "0b1010:NUMBER", ".5:NUMBER");
    }

    @Test
    void knowsModernContextualKeywords() {
        assertThat(tokens("public sealed interface Shape permits Circle {}")).contains("sealed:KEYWORD", "permits:KEYWORD");
        assertThat(tokens("var p = new Point(1, 2);")).startsWith("var:KEYWORD");
        assertThat(tokens("public non-sealed class Square {}")).contains("non-sealed:KEYWORD");
    }
}
