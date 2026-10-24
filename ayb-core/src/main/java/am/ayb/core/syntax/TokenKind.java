package am.ayb.core.syntax;

/** What a piece of source text is, for choosing its colour. */
public enum TokenKind {
    KEYWORD,
    TYPE,
    CONSTANT,
    METHOD_CALL,
    IDENTIFIER,
    ANNOTATION,
    STRING,
    CHAR,
    NUMBER,
    COMMENT,
    JAVADOC,
    OPERATOR,
    PUNCTUATION
}
