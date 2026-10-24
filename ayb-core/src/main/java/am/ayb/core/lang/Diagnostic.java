package am.ayb.core.lang;

import am.ayb.core.text.TextRange;

/** A problem the language server found in a file: a compile error, a warning or a hint. */
public record Diagnostic(TextRange range, Severity severity, String message, String code) {

    public enum Severity { ERROR, WARNING, INFO, HINT }

    public boolean isError() {
        return severity == Severity.ERROR;
    }
}
