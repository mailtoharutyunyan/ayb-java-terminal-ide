package am.ayb.core.run;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConsoleTest {

    @Test
    void splitsLinesEvenWhenChunksBreakAnywhere() {
        Console console = new Console();
        console.append("first li");
        console.append("ne\nsecond");
        console.append(" line\n");

        assertThat(console.lines()).extracting(Console.Line::text).containsExactly("first line", "second line");
    }

    @Test
    void understandsAnsiColoursAndDropsOtherEscapes() {
        Console console = new Console();
        console.append("\u001b[32mINFO\u001b[0m started\u001b[2K\u001b]0;title\u0007 ok\n");

        List<Console.Run> runs = console.lines().getFirst().runs();
        assertThat(console.lines().getFirst().text()).isEqualTo("INFO started ok");
        assertThat(runs.getFirst().text()).isEqualTo("INFO");
        assertThat(runs.getFirst().style().foreground()).isEqualTo(0x5C962C);
        assertThat(runs.get(1).style()).isEqualTo(Console.Style.PLAIN);
    }

    @Test
    void escapeSequencesSplitAcrossChunksStillApply() {
        Console console = new Console();
        console.append("\u001b[1;3");
        console.append("8;2;10;20;30mrgb\n");

        Console.Style style = console.lines().getFirst().runs().getFirst().style();
        assertThat(style.bold()).isTrue();
        assertThat(style.foreground()).isEqualTo(0x0A141E);
    }

    @Test
    void carriageReturnRedrawsTheLine() {
        Console console = new Console();
        console.append("10%\r50%\r100%\n");

        assertThat(console.lines()).extracting(Console.Line::text).containsExactly("100%");
    }

    @Test
    void systemLinesAreMarked() {
        Console console = new Console();
        console.append("partial");
        console.system("Process finished with exit code 0", Console.Source.SYSTEM);

        assertThat(console.lines()).extracting(Console.Line::text).containsExactly("partial", "Process finished with exit code 0");
        assertThat(console.lines().getLast().runs().getFirst().source()).isEqualTo(Console.Source.SYSTEM);
    }
}
