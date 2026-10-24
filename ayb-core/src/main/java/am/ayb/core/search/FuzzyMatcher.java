package am.ayb.core.search;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Matches names the way IDE "go to class" boxes do: pattern letters must appear in
 * order, and each run of letters starts at a word of the name — so {@code NPE} and
 * {@code npe} both find {@code NullPointerException}, and {@code NuPoEx} does too.
 *
 * <ul>
 *   <li>Words start at the first character, at an upper-case letter that follows a
 *       lower-case letter or digit, after {@code _ . $ - } or a space, and at each digit run.</li>
 *   <li>An upper-case pattern letter must land on an upper-case letter or a word start,
 *       unless the whole pattern is in one case.</li>
 *   <li>{@code *} or a space inside the pattern means "anything here"; after it, a run of
 *       three or more letters may also start in the middle of a word.</li>
 *   <li>A trailing space means the name must end there.</li>
 *   <li>A dot in the pattern matches a dot in the name; other runs never jump over a dot.</li>
 * </ul>
 */
public final class FuzzyMatcher {

    /** A successful match: its score (higher is better) and the matched character positions, for highlighting. */
    public record Match(String name, int score, int[] positions) {

        public boolean isMatched(int index) {
            return Arrays.binarySearch(positions, index) >= 0;
        }
    }

    private record PatternChar(char value, boolean afterWildcard, int runLength) {
    }

    private final String source;
    private final PatternChar[] chars;
    private final boolean matchAnywhere;
    private final boolean mustEnd;
    private final boolean singleCase;
    private final boolean qualified;   // the pattern has a dot, so dots in the name become hard boundaries

    private FuzzyMatcher(String source, PatternChar[] chars, boolean matchAnywhere, boolean mustEnd, boolean singleCase) {
        this.source = source;
        this.chars = chars;
        this.matchAnywhere = matchAnywhere;
        this.mustEnd = mustEnd;
        this.singleCase = singleCase;
        this.qualified = Arrays.stream(chars).anyMatch(c -> c.value() == '.');
    }

    /**
     * @param pattern       what the user typed
     * @param matchAnywhere let the first run start in the middle of the name, as file and class search do
     */
    public static FuzzyMatcher compile(String pattern, boolean matchAnywhere) {
        boolean mustEnd = pattern.endsWith(" ") && !pattern.isBlank();
        String trimmed = pattern.strip();
        boolean userStar = trimmed.startsWith("*");

        List<Character> letters = new ArrayList<>();
        List<Boolean> wildcards = new ArrayList<>();
        boolean pendingWildcard = false;
        for (char c : trimmed.toCharArray()) {
            if (c == '*' || c == ' ') {
                pendingWildcard = true;
            } else {
                letters.add(c);
                wildcards.add(pendingWildcard);
                pendingWildcard = false;
            }
        }

        PatternChar[] chars = new PatternChar[letters.size()];
        for (int i = 0; i < chars.length; i++) {
            int run = 1;
            while (i + run < chars.length && !wildcards.get(i + run)) {
                run++;
            }
            chars[i] = new PatternChar(letters.get(i), wildcards.get(i), run);
        }

        String letterText = letters.stream().map(String::valueOf).reduce("", String::concat);
        boolean singleCase = letterText.equals(letterText.toLowerCase()) || letterText.equals(letterText.toUpperCase());
        return new FuzzyMatcher(pattern, chars, matchAnywhere || userStar, mustEnd, singleCase);
    }

    public String pattern() {
        return source;
    }

    public boolean isEmpty() {
        return chars.length == 0;
    }

    public Optional<Match> match(String name) {
        if (chars.length == 0) {
            return Optional.of(new Match(name, 0, new int[0]));
        }
        if (name.length() < chars.length) {
            return Optional.empty();
        }
        boolean[] wordStarts = wordStarts(name);
        Search search = new Search(name, wordStarts);
        Result best = search.best(0, -1);
        if (best == null) {
            return Optional.empty();
        }
        int score = best.score();
        if (name.equalsIgnoreCase(source.strip())) {
            score += 5000;
        }
        return Optional.of(new Match(name, score, best.positions()));
    }

    /** Orders matches the way the list should show them: exact names, then score, then shorter names. */
    public Comparator<Match> ranking() {
        String exact = source.strip();
        return Comparator.<Match, Boolean>comparing(m -> !m.name().equalsIgnoreCase(exact))
                .thenComparing(Match::score, Comparator.reverseOrder())
                .thenComparingInt(m -> m.name().length())
                .thenComparing(Match::name, String.CASE_INSENSITIVE_ORDER);
    }

    private record Result(int score, int[] positions) {
    }

    /** Best-scoring placement of the remaining pattern characters, memoised per (pattern index, previous position). */
    private final class Search {
        private final String name;
        private final boolean[] wordStarts;
        private final Result[][] memo;
        private final boolean[][] seen;

        Search(String name, boolean[] wordStarts) {
            this.name = name;
            this.wordStarts = wordStarts;
            this.memo = new Result[chars.length + 1][name.length() + 1];
            this.seen = new boolean[chars.length + 1][name.length() + 1];
        }

        Result best(int index, int previous) {
            if (index == chars.length) {
                return !mustEnd || noWordAfter(previous) ? new Result(0, new int[0]) : null;
            }
            int memoColumn = previous + 1;
            if (seen[index][memoColumn]) {
                return memo[index][memoColumn];
            }
            seen[index][memoColumn] = true;

            Result best = null;
            for (int position = previous + 1; position < name.length(); position++) {
                if (!canPlace(index, previous, position)) {
                    if (crossesDot(previous, position, index)) {
                        break;
                    }
                    continue;
                }
                Result rest = best(index + 1, position);
                if (rest == null) {
                    continue;
                }
                int score = rest.score() + scoreFor(index, previous, position);
                if (best == null || score > best.score()) {
                    int[] positions = new int[rest.positions().length + 1];
                    positions[0] = position;
                    System.arraycopy(rest.positions(), 0, positions, 1, rest.positions().length);
                    best = new Result(score, positions);
                }
            }
            memo[index][memoColumn] = best;
            return best;
        }

        private boolean canPlace(int index, int previous, int position) {
            PatternChar p = chars[index];
            char c = name.charAt(position);
            if (Character.toLowerCase(c) != Character.toLowerCase(p.value())) {
                return false;
            }
            if (Character.isUpperCase(p.value()) && !singleCase && !Character.isUpperCase(c) && !wordStarts[position]) {
                return false;
            }
            boolean consecutive = position == previous + 1 && previous >= 0;
            if (consecutive || p.value() == '.') {
                return true;
            }
            if (index == 0 && !matchAnywhere) {
                return position == 0;
            }
            if (wordStarts[position]) {
                return true;
            }
            // After a wildcard (or anywhere at the start) a longer run may begin mid-word.
            boolean wildcardStart = p.afterWildcard() || (index == 0 && matchAnywhere);
            return wildcardStart && p.runLength() >= 3;
        }

        /** In a qualified pattern, once we pass a dot the pattern hasn't reached yet, no later position can work. */
        private boolean crossesDot(int previous, int position, int index) {
            return qualified && name.charAt(position) == '.' && chars[index].value() != '.'
                    && previous >= 0 && !chars[index].afterWildcard();
        }

        private int scoreFor(int index, int previous, int position) {
            char p = chars[index].value();
            char c = name.charAt(position);
            int score = 0;
            boolean newRun = index == 0 || position != previous + 1;
            if (newRun) {
                score -= 1;
            }
            if (index == 0) {
                if (wordStarts[position]) {
                    score += 1000;
                }
                if (position == 0) {
                    score += 10000;
                    if (p == c) {
                        score += 150;
                    }
                }
            } else if (newRun) {
                score -= 10 * skippedWords(previous + 1, position);
            }
            if (Character.isUpperCase(p) && Character.isUpperCase(c)) {
                score += 50;
            } else if (Character.isLowerCase(p) && Character.isLowerCase(c) && wordStarts[position]) {
                score += 1;
            }
            if (index == chars.length - 1 && position == name.length() - 1) {
                score += 2;
            }
            return score;
        }

        private int skippedWords(int from, int to) {
            int skipped = 0;
            for (int i = from; i < to; i++) {
                if (wordStarts[i]) {
                    skipped++;
                }
            }
            return skipped;
        }

        private boolean noWordAfter(int last) {
            for (int i = last + 1; i < name.length(); i++) {
                if (wordStarts[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    static boolean[] wordStarts(String name) {
        boolean[] starts = new boolean[name.length()];
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (isSeparator(c)) {
                continue;
            }
            if (i == 0) {
                starts[i] = true;
                continue;
            }
            char before = name.charAt(i - 1);
            boolean afterSeparator = isSeparator(before);
            boolean hump = Character.isUpperCase(c) && (Character.isLowerCase(before) || Character.isDigit(before));
            boolean endOfAcronym = Character.isUpperCase(c) && Character.isUpperCase(before)
                    && i + 1 < name.length() && Character.isLowerCase(name.charAt(i + 1));
            boolean digitRun = Character.isDigit(c) && !Character.isDigit(before);
            starts[i] = afterSeparator || hump || endOfAcronym || digitRun;
        }
        return starts;
    }

    private static boolean isSeparator(char c) {
        return c == '_' || c == '.' || c == '$' || c == '-' || c == ' ' || c == '/';
    }
}
