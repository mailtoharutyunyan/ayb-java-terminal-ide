package am.ayb.core.lang;

import am.ayb.core.text.TextPosition;
import am.ayb.core.text.TextRange;

import java.util.ArrayList;
import java.util.List;

/**
 * One element of a file's structure — a class, method or field — with its children.
 *
 * @param range          the whole element, used to find what encloses the caret
 * @param selectionRange just the name, where the caret goes when the element is chosen
 */
public record OutlineNode(String name, String detail, Symbol.Kind kind, TextRange range, TextRange selectionRange, List<OutlineNode> children) {

    /** The chain of elements around a position, outermost first — what the breadcrumbs show. */
    public static List<OutlineNode> pathTo(List<OutlineNode> roots, TextPosition position) {
        List<OutlineNode> path = new ArrayList<>();
        List<OutlineNode> level = roots;
        boolean descended = true;
        while (descended) {
            descended = false;
            for (OutlineNode node : level) {
                if (node.range().contains(position) || node.range().end().equals(position)) {
                    path.add(node);
                    level = node.children();
                    descended = true;
                    break;
                }
            }
        }
        return path;
    }
}
