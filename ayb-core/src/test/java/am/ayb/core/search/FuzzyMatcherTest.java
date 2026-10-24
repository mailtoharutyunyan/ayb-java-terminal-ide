package am.ayb.core.search;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class FuzzyMatcherTest {

    private static boolean matches(String pattern, String name) {
        return FuzzyMatcher.compile(pattern, true).match(name).isPresent();
    }

    private static List<String> ranked(String pattern, String... names) {
        FuzzyMatcher matcher = FuzzyMatcher.compile(pattern, true);
        return Stream.of(names)
                .flatMap(n -> matcher.match(n).stream())
                .sorted(matcher.ranking())
                .map(FuzzyMatcher.Match::name)
                .toList();
    }

    @Test
    void matchesCamelHumps() {
        assertThat(matches("NPE", "NullPointerException")).isTrue();
        assertThat(matches("npe", "NullPointerException")).isTrue();
        assertThat(matches("NuPoEx", "NullPointerException")).isTrue();
        assertThat(matches("NullPE", "NullPointerException")).isTrue();
    }

    @Test
    void rejectsLettersOutOfOrderOrMissing() {
        assertThat(matches("PNE", "NullPointerException")).isFalse();
        assertThat(matches("NPX", "NullPointerException")).isFalse();
        assertThat(matches("toolong", "Tool")).isFalse();
    }

    @Test
    void upperCaseLettersMustHitHumpsInMixedCasePatterns() {
        assertThat(matches("uSer", "UserService")).isTrue();
        assertThat(matches("uRvice", "UserService")).isFalse();
    }

    @Test
    void dotsSeparateQualifiedNames() {
        assertThat(matches("j.u.Li", "java.util.List")).isTrue();
        assertThat(matches("j.u.Li", "java.util.concurrent.Lock")).isFalse();
    }

    @Test
    void wildcardsSkipAnything() {
        assertThat(matches("*Controller", "UserController")).isTrue();
        assertThat(matches("us*troll", "UserController")).isTrue();   // a 3+ letter run after * may start mid-word
        assertThat(matches("us*ctl", "UserController")).isFalse();    // but letters still follow humps or run together
        assertThat(matches("app yml", "application.yml")).isTrue();
    }

    @Test
    void trailingSpaceMeansTheNameEndsThere() {
        assertThat(matches("UserServ ", "UserService")).isTrue();
        assertThat(matches("UserServ ", "UserServiceImpl")).isFalse();
    }

    @Test
    void matchesFileNamesWithExtensions() {
        assertThat(matches("appjava", "Application.java")).isTrue();
        assertThat(matches("pom", "pom.xml")).isTrue();
    }

    @Test
    void ranksExactThenPrefixThenHumps() {
        assertThat(ranked("App", "SpringApplication", "Application", "App", "MyAppConfig"))
                .containsExactly("App", "Application", "MyAppConfig", "SpringApplication");
    }

    @Test
    void prefersFewerSkippedWords() {
        assertThat(ranked("UC", "UserCacheController", "UserController"))
                .containsExactly("UserController", "UserCacheController");
    }

    @Test
    void reportsMatchedPositionsForHighlighting() {
        FuzzyMatcher.Match match = FuzzyMatcher.compile("NPE", true).match("NullPointerException").orElseThrow();

        assertThat(match.positions()).containsExactly(0, 4, 11);
        assertThat(match.isMatched(4)).isTrue();
        assertThat(match.isMatched(5)).isFalse();
    }

    @Test
    void findsWordStarts() {
        boolean[] starts = FuzzyMatcher.wordStarts("parseHTTPResponse2xx_ok");
        assertThat(starts[0]).isTrue();                        // p
        assertThat(starts[5]).isTrue();                        // H of HTTP
        assertThat(starts[6]).isFalse();                       // T inside the acronym
        assertThat(starts[9]).isTrue();                        // R of Response, ends the acronym
        assertThat(starts["parseHTTPResponse".length()]).isTrue();   // 2 starts a digit run
        assertThat(starts["parseHTTPResponse2xx_".length()]).isTrue(); // o after _
    }
}
