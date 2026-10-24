package am.ayb.core.run;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MainClassTest {

    @Test
    void findsTheMainClassAndItsLines() {
        List<String> source = List.of(
                "package dev.demo.library;",
                "",
                "/** Starts the library. main(String[] args) in a comment does not count. */",
                "public class Main {",
                "    public static void main(String[] args) {",
                "    }",
                "}");

        MainClass main = MainClass.find("Main.java", source).orElseThrow();

        assertThat(main.qualifiedName()).isEqualTo("dev.demo.library.Main");
        assertThat(main.classLine()).isEqualTo(3);
        assertThat(main.mainLine()).isEqualTo(4);
    }

    @Test
    void acceptsVarargsAndModernInstanceMain() {
        assertThat(MainClass.find("A.java", List.of("class A {", "  public static void main(String... a) {}", "}"))).isPresent();
        assertThat(MainClass.find("B.java", List.of("class B {", "  void main() {}", "}"))).isPresent();
    }

    @Test
    void ignoresFilesWithoutMain() {
        assertThat(MainClass.find("Book.java", List.of("public record Book(String title) {}"))).isEmpty();
        assertThat(MainClass.find("Main.java", List.of("class Main {", "  String s = \"void main(String[] a)\";", "}"))).isEmpty();
        assertThat(MainClass.find("pom.xml", List.of("<project/>"))).isEmpty();
    }
}
