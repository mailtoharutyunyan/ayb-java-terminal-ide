package am.ayb.core.text;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TextBufferTest {

    @Test
    void splitsLinesAndKeepsTheOriginalSeparator() {
        TextBuffer unix = new TextBuffer("a\nb\n");
        TextBuffer windows = new TextBuffer("a\r\nb\r\n");

        assertThat(unix.lineCount()).isEqualTo(3);
        assertThat(windows.lineCount()).isEqualTo(3);
        assertThat(windows.line(1)).isEqualTo("b");
        assertThat(unix.text()).isEqualTo("a\nb\n");
        assertThat(windows.text()).isEqualTo("a\r\nb\r\n");
    }

    @Test
    void insertsSingleAndMultiLineText() {
        TextBuffer buffer = new TextBuffer("hello world");

        TextPosition afterComma = buffer.insert(new TextPosition(0, 5), ",");
        TextPosition afterBlock = buffer.insert(new TextPosition(0, 6), " dear\n  big\n ");

        assertThat(afterComma).isEqualTo(new TextPosition(0, 6));
        assertThat(afterBlock).isEqualTo(new TextPosition(2, 1));
        assertThat(buffer.text()).isEqualTo("hello, dear\n  big\n  world");
    }

    @Test
    void deletesAcrossLinesAndReturnsTheRemovedText() {
        TextBuffer buffer = new TextBuffer("one\ntwo\nthree");

        String removed = buffer.delete(TextRange.of(0, 2, 2, 2));

        assertThat(removed).isEqualTo("e\ntwo\nth");
        assertThat(buffer.text()).isEqualTo("onree");
    }

    @Test
    void clampsPositionsPastTheEnd() {
        TextBuffer buffer = new TextBuffer("ab\nc");

        assertThat(buffer.clamp(new TextPosition(0, 99))).isEqualTo(new TextPosition(0, 2));
        assertThat(buffer.clamp(new TextPosition(99, 0))).isEqualTo(new TextPosition(1, 0));
        assertThat(buffer.end()).isEqualTo(new TextPosition(1, 1));
    }
}
