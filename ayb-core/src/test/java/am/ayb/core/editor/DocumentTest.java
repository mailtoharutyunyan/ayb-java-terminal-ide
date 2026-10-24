package am.ayb.core.editor;

import am.ayb.core.text.TextPosition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentTest {

    private static Document doc(String text) {
        return new Document(Path.of("Demo.java"), text);
    }

    @Test
    void typingRunsUndoAsOneStep() {
        Document doc = doc("");
        for (char c : "hello".toCharArray()) {
            doc.type(String.valueOf(c));
        }
        doc.type(" ");
        doc.type("w");

        doc.undo();
        assertThat(doc.text()).isEqualTo("hello ");
        doc.undo();
        assertThat(doc.text()).isEqualTo("hello");
        doc.undo();
        assertThat(doc.text()).isEmpty();
        doc.redo();
        assertThat(doc.text()).isEqualTo("hello");
    }

    @Test
    void enterKeepsIndentationAndIndentsAfterABrace() {
        Document doc = doc("    void run() {");
        doc.moveCaretTo(new TextPosition(0, 16));

        doc.newline();

        assertThat(doc.text()).isEqualTo("    void run() {\n        ");
        assertThat(doc.caret()).isEqualTo(new TextPosition(1, 8));
    }

    @Test
    void enterBetweenBracesOpensABlock() {
        Document doc = doc("if (ok) {}");
        doc.moveCaretTo(new TextPosition(0, 9));

        doc.newline();

        assertThat(doc.text()).isEqualTo("if (ok) {\n    \n}");
        assertThat(doc.caret()).isEqualTo(new TextPosition(1, 4));
    }

    @Test
    void backspaceInIndentationRemovesAWholeLevel() {
        Document doc = doc("        x");
        doc.moveCaretTo(new TextPosition(0, 8));

        doc.backspace();

        assertThat(doc.text()).isEqualTo("    x");
    }

    @Test
    void backspaceAtLineStartJoinsLines() {
        Document doc = doc("ab\ncd");
        doc.moveCaretTo(new TextPosition(1, 0));

        doc.backspace();

        assertThat(doc.text()).isEqualTo("abcd");
        assertThat(doc.caret()).isEqualTo(new TextPosition(0, 2));
    }

    @Test
    void typingReplacesTheSelection() {
        Document doc = doc("String name = value;");
        doc.selectWordAt(new TextPosition(0, 9));

        assertThat(doc.selectedText()).isEqualTo("name");
        doc.type("title");

        assertThat(doc.text()).isEqualTo("String title = value;");
    }

    @Test
    void upAndDownRememberTheColumnThroughShortLines() {
        Document doc = doc("a long line\nx\nanother line");
        doc.moveCaretTo(new TextPosition(0, 7));

        doc.down(false);
        assertThat(doc.caret()).isEqualTo(new TextPosition(1, 1));
        doc.down(false);
        assertThat(doc.caret()).isEqualTo(new TextPosition(2, 7));
    }

    @Test
    void homeTogglesBetweenTextStartAndColumnZero() {
        Document doc = doc("    return x;");
        doc.moveCaretTo(new TextPosition(0, 10));

        doc.home(false);
        assertThat(doc.caret().column()).isEqualTo(4);
        doc.home(false);
        assertThat(doc.caret().column()).isZero();
    }

    @Test
    void shiftMovementSelects() {
        Document doc = doc("hello world");

        doc.wordRight(true);

        assertThat(doc.selectedText()).isEqualTo("hello ");
    }

    @Test
    void tracksUnsavedChanges(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("A.java");
        Files.writeString(file, "class A {}");
        Document doc = Document.open(file);

        assertThat(doc.isModified()).isFalse();
        doc.moveCaretTo(new TextPosition(0, 9));
        doc.type("int x;");
        assertThat(doc.isModified()).isTrue();

        doc.undo();
        assertThat(doc.isModified()).as("undo back to the saved text").isFalse();
        doc.redo();

        doc.save();
        assertThat(doc.isModified()).isFalse();
        assertThat(Files.readString(file)).isEqualTo("class A {int x;}");
    }
}
