package am.ayb.core.lang;

import am.ayb.core.text.TextRange;

import java.nio.file.Path;

/**
 * A place in the project. {@code file} is null when the target has no file on disk,
 * for example a class inside a library jar; {@code uri} then carries the server's address for it.
 */
public record Location(Path file, String uri, TextRange range) {
}
