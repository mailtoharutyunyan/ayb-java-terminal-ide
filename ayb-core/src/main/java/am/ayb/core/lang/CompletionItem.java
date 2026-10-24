package am.ayb.core.lang;

import am.ayb.core.text.TextRange;

/**
 * One suggestion in the completion popup.
 *
 * @param label       what the list shows, e.g. {@code println(String x)}
 * @param detail      secondary text, usually the return type or owning class
 * @param kind        what kind of element this is, used to pick an icon
 * @param insertText  text to insert when the item is chosen
 * @param replaceRange the range the insert text replaces, or null to insert at the caret
 */
public record CompletionItem(String label, String detail, Kind kind, String insertText, TextRange replaceRange) {

    public enum Kind { CLASS, INTERFACE, ENUM, METHOD, CONSTRUCTOR, FIELD, VARIABLE, CONSTANT, KEYWORD, SNIPPET, MODULE, OTHER }
}
