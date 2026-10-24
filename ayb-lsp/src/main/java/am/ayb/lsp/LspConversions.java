package am.ayb.lsp;

import am.ayb.core.lang.CompletionItem;
import am.ayb.core.lang.Diagnostic;
import am.ayb.core.lang.Location;
import am.ayb.core.lang.Symbol;
import am.ayb.core.text.TextPosition;
import am.ayb.core.text.TextRange;
import org.eclipse.lsp4j.CompletionItemKind;
import org.eclipse.lsp4j.DiagnosticSeverity;
import org.eclipse.lsp4j.Position;
import org.eclipse.lsp4j.Range;
import org.eclipse.lsp4j.SymbolKind;
import org.eclipse.lsp4j.jsonrpc.messages.Either;

import java.net.URI;
import java.nio.file.Path;

/** Translates between LSP4J types and Ayb's own model, so nothing outside this module sees LSP4J. */
final class LspConversions {

    private LspConversions() {
    }

    static String uri(Path file) {
        return file.toAbsolutePath().normalize().toUri().toString();
    }

    /** Returns null for URIs that are not files on disk, such as {@code jdt://} class-file URIs. */
    static Path path(String uri) {
        URI parsed = URI.create(uri);
        return "file".equalsIgnoreCase(parsed.getScheme()) ? Path.of(parsed).normalize() : null;
    }

    static Position position(TextPosition position) {
        return new Position(position.line(), position.column());
    }

    static TextPosition position(Position position) {
        return new TextPosition(position.getLine(), position.getCharacter());
    }

    static TextRange range(Range range) {
        return new TextRange(position(range.getStart()), position(range.getEnd()));
    }

    static Diagnostic diagnostic(org.eclipse.lsp4j.Diagnostic d) {
        String message = d.getMessage() == null ? "" : d.getMessage().map(text -> text, markup -> markup.getValue());
        String code = d.getCode() == null ? "" : d.getCode().map(text -> text, String::valueOf);
        return new Diagnostic(range(d.getRange()), severity(d.getSeverity()), message, code);
    }

    static Location location(org.eclipse.lsp4j.Location l) {
        return new Location(path(l.getUri()), l.getUri(), range(l.getRange()));
    }

    static Location location(org.eclipse.lsp4j.LocationLink l) {
        return new Location(path(l.getTargetUri()), l.getTargetUri(), range(l.getTargetSelectionRange()));
    }

    static CompletionItem completion(org.eclipse.lsp4j.CompletionItem item) {
        String insertText = item.getInsertText() != null ? item.getInsertText() : item.getLabel();
        TextRange replaceRange = null;
        Either<org.eclipse.lsp4j.TextEdit, org.eclipse.lsp4j.InsertReplaceEdit> edit = item.getTextEdit();
        if (edit != null) {
            if (edit.isLeft()) {
                insertText = edit.getLeft().getNewText();
                replaceRange = range(edit.getLeft().getRange());
            } else {
                insertText = edit.getRight().getNewText();
                replaceRange = range(edit.getRight().getReplace());
            }
        }
        String detail = item.getDetail() != null ? item.getDetail()
                : item.getLabelDetails() != null && item.getLabelDetails().getDescription() != null
                        ? item.getLabelDetails().getDescription() : "";
        return new CompletionItem(item.getLabel(), detail, completionKind(item.getKind()), insertText, replaceRange);
    }

    static Symbol.Kind symbolKind(SymbolKind kind) {
        if (kind == null) {
            return Symbol.Kind.OTHER;
        }
        return switch (kind) {
            case Class -> Symbol.Kind.CLASS;
            case Interface -> Symbol.Kind.INTERFACE;
            case Enum -> Symbol.Kind.ENUM;
            case Struct -> Symbol.Kind.RECORD;
            case Method, Function -> Symbol.Kind.METHOD;
            case Constructor -> Symbol.Kind.CONSTRUCTOR;
            case Field, Property, EnumMember -> Symbol.Kind.FIELD;
            case Constant -> Symbol.Kind.CONSTANT;
            case Package, Namespace, Module -> Symbol.Kind.PACKAGE;
            default -> Symbol.Kind.OTHER;
        };
    }

    private static Diagnostic.Severity severity(DiagnosticSeverity severity) {
        if (severity == null) {
            return Diagnostic.Severity.ERROR;
        }
        return switch (severity) {
            case Error -> Diagnostic.Severity.ERROR;
            case Warning -> Diagnostic.Severity.WARNING;
            case Information -> Diagnostic.Severity.INFO;
            case Hint -> Diagnostic.Severity.HINT;
        };
    }

    private static CompletionItem.Kind completionKind(CompletionItemKind kind) {
        if (kind == null) {
            return CompletionItem.Kind.OTHER;
        }
        return switch (kind) {
            case Class -> CompletionItem.Kind.CLASS;
            case Interface -> CompletionItem.Kind.INTERFACE;
            case Enum -> CompletionItem.Kind.ENUM;
            case Method, Function -> CompletionItem.Kind.METHOD;
            case Constructor -> CompletionItem.Kind.CONSTRUCTOR;
            case Field, Property, EnumMember -> CompletionItem.Kind.FIELD;
            case Variable -> CompletionItem.Kind.VARIABLE;
            case Constant -> CompletionItem.Kind.CONSTANT;
            case Keyword -> CompletionItem.Kind.KEYWORD;
            case Snippet -> CompletionItem.Kind.SNIPPET;
            case Module -> CompletionItem.Kind.MODULE;
            default -> CompletionItem.Kind.OTHER;
        };
    }
}
