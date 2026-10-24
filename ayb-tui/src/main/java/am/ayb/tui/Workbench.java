package am.ayb.tui;

import am.ayb.core.editor.Document;
import am.ayb.core.lang.CompletionItem;
import am.ayb.core.lang.Diagnostic;
import am.ayb.core.lang.LanguageService;
import am.ayb.core.lang.Location;
import am.ayb.core.lang.ServerStatus;
import am.ayb.core.project.Project;
import am.ayb.core.project.ProjectNode;
import am.ayb.core.text.TextPosition;
import am.ayb.core.text.TextRange;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;
import dev.tamboui.terminal.Frame;
import dev.tamboui.tui.event.Event;
import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.MouseEvent;
import dev.tamboui.tui.event.MouseEventKind;
import dev.tamboui.tui.event.PasteEvent;
import dev.tamboui.tui.event.ResizeEvent;
import dev.tamboui.tui.event.TickEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * The whole IDE screen: tool stripe, project tree, editor, problems panel, status bar and
 * popups. It owns the UI state, routes keyboard and mouse input, and talks to the language
 * service. Everything here runs on the render thread; background results are posted back
 * through {@code ui}.
 */
public final class Workbench {

    private enum Focus { TREE, EDITOR, PROBLEMS, STRUCTURE, RUN }

    /** Which tool window the bottom area shows; like IntelliJ, one at a time. */
    private enum Bottom { PROBLEMS, RUN }

    private static final int STRIPE_WIDTH = 4;
    private static final long OUTLINE_DELAY_MILLIS = 400;
    private static final long DOUBLE_CLICK_MILLIS = 350;

    private final Project project;
    private final LanguageService language;
    private final Consumer<Runnable> ui;
    private final Runnable quit;
    private final AtomicBoolean dirty = new AtomicBoolean(true);

    private final ProjectView tree;
    private final EditorView editorView = new EditorView();
    private final ProblemsView problems;
    private final StructureView structure = new StructureView();
    private final RunView runView = new RunView();
    private final RunController runs;
    private Rect runWidget = Rect.ZERO;
    private Rect stopWidget = Rect.ZERO;
    private final StatusBar statusBar = new StatusBar();
    private final Clipboard clipboard = new Clipboard();
    private final String branch;

    private final List<OpenEditor> editors = new ArrayList<>();
    private final Map<Path, List<Diagnostic>> diagnostics = new HashMap<>();
    private int active;
    private Focus focus = Focus.TREE;
    private boolean showTree = true;
    private boolean showBottom;
    private Bottom bottom = Bottom.PROBLEMS;
    private boolean showStructure = true;
    private int treeWidth = -1;        // -1 until the first frame picks a width from the screen size
    private long lastEditTime;
    private boolean completeAfterEdit;   // ask for completion once the server has the new text
    private ServerStatus status = ServerStatus.of(ServerStatus.State.STOPPED, "");
    private volatile List<Path> fileIndex = List.of();

    private SearchPopup search;
    private CompletionPopup completion;
    private String notice = "";
    private long noticeUntil;
    private boolean confirmQuit;

    // Layout from the last frame, for hit-testing the mouse.
    private Rect toolbarArea = Rect.ZERO;
    private Rect searchButton = Rect.ZERO;
    private Rect stripeArea = Rect.ZERO;
    private Rect rightStripeArea = Rect.ZERO;
    private Rect structureArea = Rect.ZERO;
    private Rect treeArea = Rect.ZERO;
    private Rect editorArea = Rect.ZERO;
    private Rect bottomArea = Rect.ZERO;
    private Rect statusArea = Rect.ZERO;
    private Rect screen = Rect.ZERO;

    // Mouse state.
    private long lastClickTime;
    private int lastClickX = -1;
    private int lastClickY = -1;
    private boolean draggingSelection;
    private boolean draggingDivider;

    public Workbench(Project project, LanguageService language, Consumer<Runnable> ui, Runnable quit) {
        this.project = project;
        this.language = language;
        this.ui = ui;
        this.quit = quit;
        this.tree = new ProjectView(project.rootNode(), shortPath(project.root()));
        this.problems = new ProblemsView(project.root());
        this.branch = readBranch(project.root());
        this.runs = new RunController(language, ui, () -> dirty.set(true));

        language.onStatus(newStatus -> post(() -> status = newStatus));
        language.onDiagnostics((file, list) -> post(() -> applyDiagnostics(file, list)));
        Thread.ofVirtual().name("ayb-file-index").start(() -> {
            List<Path> files = project.files();
            post(() -> {
                fileIndex = files;
                if (search != null) {
                    search.filesIndexed(files);
                }
            });
        });
    }

    public String windowTitle() {
        return project.name() + " — ayb";
    }

    // ---- background → UI ---------------------------------------------------------------

    private void post(Runnable change) {
        ui.accept(() -> {
            change.run();
            dirty.set(true);
        });
    }

    private void applyDiagnostics(Path file, List<Diagnostic> list) {
        if (list.isEmpty()) {
            diagnostics.remove(file);
        } else {
            diagnostics.put(file, list);
        }
        for (OpenEditor editor : editors) {
            if (editor.document.file().equals(file)) {
                editor.diagnostics = list;
            }
        }
        problems.update(diagnostics);
    }

    // ---- events ------------------------------------------------------------------------

    /** Handles one event; returns true when the screen needs to be redrawn. */
    public boolean handle(Event event) {
        return switch (event) {
            case KeyEvent key -> {
                onKey(key);
                yield true;
            }
            case MouseEvent mouse -> onMouse(mouse);
            case PasteEvent paste -> {
                onPaste(paste.text());
                yield true;
            }
            case ResizeEvent resize -> true;
            case TickEvent tick -> {
                refreshOutlineIfStale();
                yield dirty.getAndSet(false) || isBusy() || noticeExpired();
            }
            default -> false;
        };
    }

    private boolean isBusy() {
        return status.state() == ServerStatus.State.STARTING || status.state() == ServerStatus.State.IMPORTING;
    }

    private boolean noticeExpired() {
        if (!notice.isEmpty() && System.currentTimeMillis() > noticeUntil) {
            notice = "";
            return true;
        }
        return false;
    }

    private void onKey(KeyEvent key) {
        if (!(key.hasCtrl() && key.isCharIgnoreCase('q'))) {
            confirmQuit = false;
        }
        if (search != null) {
            onSearchKey(key);
            return;
        }
        if (key.hasCtrl() && key.isCharIgnoreCase('q')) {
            requestQuit();
            return;
        }
        if (key.hasCtrl() && (key.isCharIgnoreCase('p') || key.isCharIgnoreCase('o'))) {
            openSearch();
            return;
        }
        if ((key.hasCtrl() && key.isCharIgnoreCase('t')) || (key.hasAlt() && key.isChar('1'))) {
            toggleTree();
            return;
        }
        // Ctrl+J cannot work: terminals send it as the same byte as Enter. Ctrl+6 arrives as Ctrl+^.
        if ((key.hasCtrl() && (key.isCharIgnoreCase('g') || key.isChar('^'))) || (key.hasAlt() && key.isChar('6'))) {
            toggleProblems();
            return;
        }
        if ((key.hasCtrl() && key.isCharIgnoreCase('k')) || (key.hasAlt() && key.isChar('7'))) {
            toggleStructure();
            return;
        }
        if (key.hasCtrl() && key.isKey(KeyCode.PAGE_UP)) {
            switchTab(-1);
            return;
        }
        if (key.hasCtrl() && key.isKey(KeyCode.PAGE_DOWN)) {
            switchTab(1);
            return;
        }
        if (key.hasCtrl() && key.isCharIgnoreCase('w')) {
            closeTab(active);
            return;
        }
        if (key.hasCtrl() && key.isCharIgnoreCase('r')) {
            runCurrent();
            return;
        }
        if (key.hasCtrl() && key.isKey(KeyCode.F2)) {
            runs.stop();
            return;
        }
        if (key.isKey(KeyCode.F2)) {
            nextProblemInFile();
            return;
        }
        switch (focus) {
            case TREE -> onTreeKey(key);
            case PROBLEMS -> onProblemsKey(key);
            case STRUCTURE -> onStructureKey(key);
            case RUN -> {
                if (key.isKey(KeyCode.ESCAPE)) {
                    focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
                } else if (key.isUp() || key.isPageUp()) {
                    scrollRun(key.isPageUp() ? -10 : -1);
                } else if (key.isDown() || key.isPageDown()) {
                    scrollRun(key.isPageDown() ? 10 : 1);
                }
            }
            case EDITOR -> onEditorKey(key);
        }
    }

    private void onTreeKey(KeyEvent key) {
        switch (key.code()) {
            case UP -> tree.moveSelection(-1);
            case DOWN -> tree.moveSelection(1);
            case PAGE_UP -> tree.moveSelection(-10);
            case PAGE_DOWN -> tree.moveSelection(10);
            case HOME -> tree.selectFirst();
            case END -> tree.selectLast();
            case RIGHT -> tree.expandOrEnter();
            case LEFT -> tree.collapseOrLeave();
            case ENTER -> tree.selectedNode().ifPresent(this::activateNode);
            case ESCAPE, TAB -> {
                if (!editors.isEmpty()) {
                    focus = Focus.EDITOR;
                }
            }
            default -> {
            }
        }
    }

    private void onStructureKey(KeyEvent key) {
        switch (key.code()) {
            case UP -> structure.moveSelection(-1);
            case DOWN -> structure.moveSelection(1);
            case ENTER -> structure.selectedNode().ifPresent(this::goToOutlineNode);
            case ESCAPE -> focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
            default -> {
            }
        }
    }

    private void onProblemsKey(KeyEvent key) {
        switch (key.code()) {
            case UP -> problems.moveSelection(-1);
            case DOWN -> problems.moveSelection(1);
            case ENTER -> problems.selectedProblem().ifPresent(p -> openFile(p.file(), p.diagnostic().range().start()));
            case ESCAPE -> focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
            default -> {
            }
        }
    }

    private void onEditorKey(KeyEvent key) {
        OpenEditor editor = activeEditor();
        if (editor == null) {
            if (key.isKey(KeyCode.ESCAPE) || key.isKey(KeyCode.TAB)) {
                focus = Focus.TREE;
            }
            return;
        }
        Document doc = editor.document;
        editor.followCaret = true;
        boolean shift = key.hasShift();
        int versionBefore = doc.version();

        if (completion != null && handleCompletionKey(key, editor)) {
            return;
        }

        if (key.hasCtrl() && key.code() == KeyCode.CHAR) {
            onEditorCtrlKey(key, editor);
        } else if (key.hasAlt() && key.code() == KeyCode.CHAR) {
            return;
        } else {
            switch (key.code()) {
                case LEFT -> {
                    if (key.hasCtrl() || key.hasAlt()) {
                        doc.wordLeft(shift);
                    } else {
                        doc.left(shift);
                    }
                }
                case RIGHT -> {
                    if (key.hasCtrl() || key.hasAlt()) {
                        doc.wordRight(shift);
                    } else {
                        doc.right(shift);
                    }
                }
                case UP -> doc.up(shift);
                case DOWN -> doc.down(shift);
                case HOME -> doc.home(shift);
                case END -> doc.end(shift);
                case PAGE_UP -> doc.pageUp(editorView.pageHeight(), shift);
                case PAGE_DOWN -> doc.pageDown(editorView.pageHeight(), shift);
                case ENTER -> doc.newline();
                case TAB -> doc.tab();
                case BACKSPACE -> doc.backspace();
                case DELETE -> doc.delete();
                case ESCAPE -> doc.moveCaretTo(doc.caret());
                case F12 -> goToDefinition(editor, doc.caret());
                case CHAR -> {
                    String text = key.string();
                    doc.type(text);
                    completeAfterEdit = text.equals(".");
                }
                default -> {
                }
            }
        }
        afterEdit(editor, versionBefore);
    }

    private void onEditorCtrlKey(KeyEvent key, OpenEditor editor) {
        Document doc = editor.document;
        char c = Character.toLowerCase(key.character());
        int code = key.codePoint();
        if (c == ' ' || c == '@' || code == 0) {
            requestCompletion(editor);
            return;
        }
        switch (c) {
            case 's' -> save(editor);
            case 'z' -> {
                if (key.hasShift()) {
                    doc.redo();
                } else {
                    doc.undo();
                }
            }
            case 'y' -> doc.redo();
            case 'a' -> doc.selectAll();
            case 'b' -> goToDefinition(editor, doc.caret());
            case 'c' -> {
                if (doc.hasSelection()) {
                    clipboard.copy(doc.selectedText());
                    showNotice("Copied");
                }
            }
            case 'x' -> {
                if (doc.hasSelection()) {
                    clipboard.copy(doc.selectedText());
                    doc.type("");
                }
            }
            case 'v' -> {
                String text = clipboard.paste();
                if (!text.isEmpty()) {
                    doc.type(text);
                }
            }
            case 'd' -> duplicateLine(doc);
            case '/', '_' -> toggleLineComment(doc);
            default -> {
            }
        }
    }

    private boolean handleCompletionKey(KeyEvent key, OpenEditor editor) {
        switch (key.code()) {
            case UP -> {
                completion.moveSelection(-1);
                return true;
            }
            case DOWN -> {
                completion.moveSelection(1);
                return true;
            }
            case ENTER, TAB -> {
                completion.selectedItem().ifPresent(item -> acceptCompletion(editor, item));
                completion = null;
                return true;
            }
            case ESCAPE -> {
                completion = null;
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** After any editor command: tell the server about text changes and keep the completion list in sync. */
    private void afterEdit(OpenEditor editor, int versionBefore) {
        Document doc = editor.document;
        if (doc.version() != versionBefore) {
            language.changed(doc.file(), doc.text());
            lastEditTime = System.currentTimeMillis();
        }
        if (completeAfterEdit) {
            // Only now: the server must see the typed "." before it is asked what can follow it.
            completeAfterEdit = false;
            requestCompletion(editor);
            return;
        }
        if (completion != null) {
            TextPosition caret = doc.caret();
            TextPosition start = completion.wordStart();
            if (caret.line() != start.line() || caret.column() < start.column()) {
                completion = null;
                return;
            }
            String typed = doc.buffer().line(caret.line()).substring(start.column(), caret.column());
            if (!typed.chars().allMatch(Character::isJavaIdentifierPart)) {
                completion = null;
                return;
            }
            completion.filter(typed);
            if (completion.isEmpty()) {
                completion = null;
            }
        }
    }

    private void onSearchKey(KeyEvent key) {
        switch (key.code()) {
            case ESCAPE -> search = null;
            case TAB -> search.nextTab();
            case UP -> search.moveSelection(-1);
            case DOWN -> search.moveSelection(1);
            case PAGE_UP -> search.moveSelection(-10);
            case PAGE_DOWN -> search.moveSelection(10);
            case ENTER -> search.selectedEntry().ifPresent(this::openSearchEntry);
            case BACKSPACE -> {
                search.backspace();
                querySymbols();
            }
            case CHAR -> {
                if (key.hasCtrl() && (key.isCharIgnoreCase('p') || key.isCharIgnoreCase('o'))) {
                    search = null;
                } else if (!key.hasCtrl() && !key.hasAlt()) {
                    search.type(key.string());
                    querySymbols();
                }
            }
            default -> {
            }
        }
    }

    private void onPaste(String text) {
        if (search != null) {
            search.type(text.replace('\n', ' ').strip());
            querySymbols();
            return;
        }
        OpenEditor editor = activeEditor();
        if (editor != null && focus == Focus.EDITOR) {
            int before = editor.document.version();
            editor.document.type(text);
            editor.followCaret = true;
            afterEdit(editor, before);
        }
    }

    // ---- mouse -------------------------------------------------------------------------

    private boolean onMouse(MouseEvent mouse) {
        int x = mouse.x();
        int y = mouse.y();
        MouseEventKind kind = mouse.kind();

        if (kind == MouseEventKind.SCROLL_UP || kind == MouseEventKind.SCROLL_DOWN) {
            scroll(x, y, kind == MouseEventKind.SCROLL_UP ? -3 : 3);
            return true;
        }
        if (kind == MouseEventKind.DRAG) {
            return drag(x, y);
        }
        if (kind == MouseEventKind.RELEASE) {
            draggingSelection = false;
            draggingDivider = false;
            return false;
        }
        if (kind != MouseEventKind.PRESS || !mouse.isLeftButton()) {
            return false;
        }

        long now = System.currentTimeMillis();
        boolean doubleClick = now - lastClickTime < DOUBLE_CLICK_MILLIS && x == lastClickX && y == lastClickY;
        lastClickTime = doubleClick ? 0 : now;
        lastClickX = x;
        lastClickY = y;
        confirmQuit = false;

        if (search != null) {
            if (search.contains(x, y)) {
                if (!search.clickTab(x, y)) {
                    search.click(x, y).ifPresent(this::openSearchEntry);
                }
            } else {
                search = null;
            }
            return true;
        }
        if (completion != null) {
            OpenEditor editor = activeEditor();
            if (completion.contains(x, y) && editor != null) {
                completion.click(x, y).ifPresent(item -> acceptCompletion(editor, item));
                completion = null;
                return true;
            }
            completion = null;
        }

        if (toolbarArea.contains(x, y)) {
            if (searchButton.contains(x, y)) {
                openSearch();
            } else if (runWidget.contains(x, y)) {
                runCurrent();
            } else if (stopWidget.contains(x, y)) {
                runs.stop();
            }
        } else if (stripeArea.contains(x, y)) {
            clickStripe(y);
        } else if (rightStripeArea.contains(x, y)) {
            if (y == rightStripeArea.top() + 1) {
                toggleStructure();
            }
        } else if (showStructure && structureArea.contains(x, y)) {
            focus = Focus.STRUCTURE;
            structure.headerAction(x, y).ifPresentOrElse(action -> toggleStructure(),
                    () -> structure.click(x, y).ifPresent(this::goToOutlineNode));
        } else if (showTree && x == treeArea.right() && y >= treeArea.top() && y < treeArea.bottom()) {
            draggingDivider = true;
        } else if (showTree && treeArea.contains(x, y)) {
            var action = tree.headerAction(x, y);
            if (action.isPresent()) {
                switch (action.get()) {
                    case LOCATE -> {
                        OpenEditor editor = activeEditor();
                        if (editor != null) {
                            tree.reveal(editor.document.file());
                        }
                    }
                    case COLLAPSE_ALL -> tree.collapseAll();
                    case HIDE -> toggleTreeOff();
                }
            } else {
                clickTree(x, y, doubleClick);
            }
        } else if (showBottom && bottom == Bottom.RUN && bottomArea.contains(x, y)) {
            focus = Focus.RUN;
            var action = runView.actionAt(x, y);
            if (action.isPresent()) {
                switch (action.get()) {
                    case RERUN -> runs.rerun();
                    case STOP -> runs.stop();
                    case HIDE -> {
                        showBottom = false;
                        focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
                    }
                }
            } else {
                runView.linkAt(x, y).ifPresent(this::openLink);
            }
        } else if (showBottom && bottomArea.contains(x, y)) {
            focus = Focus.PROBLEMS;
            if (problems.headerAction(x, y).isPresent()) {
                showBottom = false;
                focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
                return true;
            }
            problems.click(x, y).ifPresent(p -> {
                if (doubleClick) {
                    openFile(p.file(), p.diagnostic().range().start());
                }
            });
        } else if (editorView.onProblemsWidget(x, y)) {
            focus = Focus.EDITOR;
            nextProblemInFile();
        } else if (editorView.crumbAt(x, y).isPresent()) {
            goToOutlineNode(editorView.crumbAt(x, y).get());
        } else if (editorView.inTabs(x, y)) {
            editorView.tabAt(x).ifPresent(hit -> {
                if (hit[1] == 1) {
                    closeTab(hit[0]);
                } else {
                    activate(hit[0]);
                }
            });
        } else if (editorView.onRunMarker(x, y)) {
            runCurrent();
        } else if (editorView.inText(x, y)) {
            clickEditor(mouse, x, y, doubleClick);
        }
        return true;
    }

    private void clickStripe(int y) {
        int row = y - stripeArea.top();
        if (row == 1) {
            toggleTree();
        } else if (row == 3) {
            openSearch();
        } else if (y == stripeArea.bottom() - 2) {
            toggleProblems();
        } else if (y == stripeArea.bottom() - 4) {
            toggleRun();
        }
    }

    private void clickTree(int x, int y, boolean doubleClick) {
        focus = Focus.TREE;
        boolean onChevron = tree.isOnChevron(x, y);
        tree.click(x, y).ifPresent(node -> {
            if (node.isDirectory() && (onChevron || doubleClick)) {
                tree.toggle(node);
            } else if (!node.isDirectory() && doubleClick) {
                openFile(node.path(), null);
            }
        });
    }

    private void clickEditor(MouseEvent mouse, int x, int y, boolean doubleClick) {
        OpenEditor editor = activeEditor();
        if (editor == null) {
            return;
        }
        focus = Focus.EDITOR;
        TextPosition position = editorView.positionAt(editor, x, y);
        if (mouse.modifiers().ctrl()) {
            editor.document.moveCaretTo(position);
            goToDefinition(editor, position);
            return;
        }
        if (doubleClick) {
            editor.document.selectWordAt(position);
            return;
        }
        if (mouse.modifiers().shift()) {
            editor.document.selectTo(position);
        } else {
            editor.document.moveCaretTo(position);
        }
        editor.followCaret = true;
        draggingSelection = true;
    }

    private boolean drag(int x, int y) {
        if (draggingDivider) {
            treeWidth = Math.clamp(x - treeArea.left(), 16, Math.max(16, screen.width() - 30));
            return true;
        }
        OpenEditor editor = activeEditor();
        if (draggingSelection && editor != null) {
            if (y < editorArea.top() + 1) {
                editor.scrollTop = Math.max(0, editor.scrollTop - 1);
            } else if (y >= editorArea.bottom()) {
                editor.scrollTop = editor.scrollTop + 1;
            }
            editor.document.selectTo(editorView.positionAt(editor, Math.max(x, editorArea.left()), y));
            editor.followCaret = false;
            return true;
        }
        return false;
    }

    private void scroll(int x, int y, int lines) {
        if (search != null) {
            search.scrollBy(lines > 0 ? 1 : -1);
        } else if (showTree && treeArea.contains(x, y)) {
            tree.scrollBy(lines);
        } else if (showBottom && bottom == Bottom.RUN && bottomArea.contains(x, y)) {
            scrollRun(lines);
        } else if (showBottom && bottomArea.contains(x, y)) {
            problems.scrollBy(lines);
        } else if (showStructure && structureArea.contains(x, y)) {
            structure.scrollBy(lines);
        } else if (editorArea.contains(x, y)) {
            OpenEditor editor = activeEditor();
            if (editor != null) {
                completion = null;
                editor.followCaret = false;
                editor.scrollTop = Math.clamp(editor.scrollTop + lines, 0, Math.max(0, editor.document.buffer().lineCount() - 3));
            }
        }
    }

    // ---- actions -----------------------------------------------------------------------

    private void activateNode(ProjectNode node) {
        if (node.isDirectory()) {
            tree.toggle(node);
        } else {
            openFile(node.path(), null);
        }
    }

    /** Opens a file in a tab (or switches to it) and optionally moves the caret. */
    public void openFile(Path file, TextPosition position) {
        search = null;
        completion = null;
        for (int i = 0; i < editors.size(); i++) {
            if (editors.get(i).document.file().equals(file)) {
                activate(i);
                placeCaret(editors.get(i), position);
                return;
            }
        }
        if (!Files.isRegularFile(file)) {
            showNotice("Cannot open " + file.getFileName() + ": not a file on disk");
            return;
        }
        try {
            Document document = Document.open(file);
            OpenEditor editor = new OpenEditor(document);
            editor.diagnostics = diagnostics.getOrDefault(file, List.of());
            int index = editors.isEmpty() ? 0 : active + 1;
            editors.add(index, editor);
            language.opened(file, document.text());
            activate(index);
            placeCaret(editor, position);
        } catch (IOException e) {
            showNotice("Cannot open " + file.getFileName() + ": " + e.getMessage());
        }
    }

    private void placeCaret(OpenEditor editor, TextPosition position) {
        if (position != null) {
            editor.document.moveCaretTo(position);
            editor.scrollTop = Math.max(0, position.line() - 8);
            editor.followCaret = true;
        }
    }

    private void activate(int index) {
        if (index < 0 || index >= editors.size()) {
            return;
        }
        active = index;
        focus = Focus.EDITOR;
        completion = null;
        structure.show(editors.get(index).outline);
        tree.reveal(editors.get(index).document.file());
    }

    private void switchTab(int delta) {
        if (!editors.isEmpty()) {
            activate(Math.floorMod(active + delta, editors.size()));
        }
    }

    private void closeTab(int index) {
        if (index < 0 || index >= editors.size()) {
            return;
        }
        OpenEditor editor = editors.get(index);
        if (editor.document.isModified()) {
            save(editor);
        }
        language.closed(editor.document.file());
        editors.remove(index);
        completion = null;
        if (editors.isEmpty()) {
            active = 0;
            focus = Focus.TREE;
        } else {
            active = Math.min(active > index ? active - 1 : active, editors.size() - 1);
        }
    }

    private void save(OpenEditor editor) {
        try {
            editor.document.save();
            language.saved(editor.document.file());
            showNotice("Saved " + editor.title());
        } catch (IOException e) {
            showNotice("Could not save " + editor.title() + ": " + e.getMessage());
        }
    }

    private void toggleTree() {
        if (showTree && focus == Focus.TREE) {
            showTree = false;
            focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
        } else {
            showTree = true;
            focus = Focus.TREE;
        }
    }

    private void toggleTreeOff() {
        showTree = false;
        focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
    }

    private void toggleStructure() {
        if (showStructure && focus == Focus.STRUCTURE) {
            showStructure = false;
            focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
        } else {
            showStructure = true;
            focus = Focus.STRUCTURE;
        }
    }

    /** Asks the server for the active file's outline once typing has paused. */
    private void refreshOutlineIfStale() {
        OpenEditor editor = activeEditor();
        if (editor == null || !status.isReady() || editor.outlineVersion == editor.document.version()
                || editor.outlineRequested == editor.document.version()
                || System.currentTimeMillis() - lastEditTime < OUTLINE_DELAY_MILLIS) {
            return;
        }
        int version = editor.document.version();
        editor.outlineRequested = version;
        language.outline(editor.document.file()).thenAccept(nodes -> post(() -> {
            editor.outline = nodes;
            editor.outlineVersion = version;
            if (activeEditor() == editor) {
                structure.show(nodes);
            }
        }));
    }

    private void goToOutlineNode(am.ayb.core.lang.OutlineNode node) {
        OpenEditor editor = activeEditor();
        if (editor != null) {
            editor.document.moveCaretTo(node.selectionRange().start());
            editor.followCaret = true;
            focus = Focus.EDITOR;
        }
    }

    private void toggleProblems() {
        if (showBottom && bottom == Bottom.PROBLEMS && focus == Focus.PROBLEMS) {
            showBottom = false;
            focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
        } else {
            showBottom = true;
            bottom = Bottom.PROBLEMS;
            focus = Focus.PROBLEMS;
        }
    }

    private void toggleRun() {
        if (showBottom && bottom == Bottom.RUN && focus == Focus.RUN) {
            showBottom = false;
            focus = editors.isEmpty() ? Focus.TREE : Focus.EDITOR;
        } else {
            showBottom = true;
            bottom = Bottom.RUN;
            focus = Focus.RUN;
        }
    }

    /** Ctrl+R: run the main class of the open file, or repeat the last run — like IntelliJ's Run. */
    private void runCurrent() {
        OpenEditor editor = activeEditor();
        RunController.Configuration configuration = null;
        if (editor != null && editor.mainClass().isPresent()) {
            configuration = new RunController.Configuration(editor.document.file(), editor.mainClass().get());
        } else if (runs.lastConfiguration() != null) {
            configuration = runs.lastConfiguration();
        }
        if (configuration == null) {
            showNotice("This file has no main method to run");
            return;
        }
        for (OpenEditor open : editors) {
            if (open.document.isModified()) {
                save(open);
            }
        }
        showBottom = true;
        bottom = Bottom.RUN;
        runView.followNewOutput();
        runs.run(configuration);
    }

    private void scrollRun(int lines) {
        if (runs.session() != null) {
            runView.scrollBy(lines, runs.session().console().lineCount());
        }
    }

    /** Opens "File.java:42" from a stack trace: the first project file with that name. */
    private void openLink(RunView.Link link) {
        fileIndex.stream()
                .filter(path -> path.getFileName().toString().equals(link.fileName()))
                .findFirst()
                .ifPresentOrElse(path -> openFile(project.root().resolve(path), new TextPosition(Math.max(0, link.line() - 1), 0)),
                        () -> showNotice(link.fileName() + " is not part of this project"));
    }

    private void openSearch() {
        completion = null;
        search = new SearchPopup(project.root(), fileIndex);
    }

    private void querySymbols() {
        String query = search.query();
        if (query.strip().length() < 2) {
            return;
        }
        language.workspaceSymbols(query.strip()).thenAccept(symbols -> post(() -> {
            if (search != null) {
                search.symbolsArrived(query, symbols);
            }
        }));
    }

    private void openSearchEntry(SearchPopup.Entry entry) {
        openFile(entry.file(), entry.position());
    }

    private void requestCompletion(OpenEditor editor) {
        Document doc = editor.document;
        TextPosition caret = doc.caret();
        String line = doc.buffer().line(caret.line());
        int start = caret.column();
        while (start > 0 && Character.isJavaIdentifierPart(line.charAt(start - 1))) {
            start--;
        }
        TextPosition wordStart = new TextPosition(caret.line(), start);
        int version = doc.version();
        language.complete(doc.file(), caret).thenAccept(items -> post(() -> {
            if (activeEditor() != editor || items.isEmpty() || doc.caret().line() != caret.line() || doc.version() < version) {
                return;
            }
            String typed = doc.buffer().line(caret.line()).substring(wordStart.column(), Math.max(wordStart.column(), doc.caret().column()));
            CompletionPopup popup = new CompletionPopup(wordStart, items, typed);
            completion = popup.isEmpty() ? null : popup;
        }));
        if (!status.isReady()) {
            showNotice("Completion is available once the Java server is ready");
        }
    }

    private void acceptCompletion(OpenEditor editor, CompletionItem item) {
        Document doc = editor.document;
        TextPosition start = completion != null ? completion.wordStart() : doc.caret();
        if (item.replaceRange() != null && item.replaceRange().start().isBefore(start)) {
            start = item.replaceRange().start();
        }
        int before = doc.version();
        doc.replace(new TextRange(start, doc.caret()), item.insertText());
        completion = null;
        afterEdit(editor, before);
    }

    private void goToDefinition(OpenEditor editor, TextPosition position) {
        language.definition(editor.document.file(), position).thenAccept(locations -> post(() -> {
            Location target = locations.stream().filter(l -> l.file() != null).findFirst().orElse(null);
            if (target == null) {
                showNotice(locations.isEmpty() ? "No definition found here" : "Definition is inside a library");
            } else {
                openFile(target.file(), target.range().start());
            }
        }));
    }

    private void nextProblemInFile() {
        OpenEditor editor = activeEditor();
        if (editor == null || editor.diagnostics.isEmpty()) {
            return;
        }
        TextPosition caret = editor.document.caret();
        Diagnostic next = editor.diagnostics.stream()
                .filter(d -> caret.isBefore(d.range().start()))
                .min((a, b) -> a.range().start().compareTo(b.range().start()))
                .orElse(editor.diagnostics.stream().min((a, b) -> a.range().start().compareTo(b.range().start())).orElseThrow());
        editor.document.moveCaretTo(next.range().start());
        editor.followCaret = true;
        showNotice(next.message());
    }

    private void duplicateLine(Document doc) {
        TextPosition caret = doc.caret();
        String line = doc.buffer().line(caret.line());
        doc.moveCaretTo(new TextPosition(caret.line(), line.length()));
        doc.type("\n" + line);
        doc.moveCaretTo(new TextPosition(caret.line() + 1, caret.column()));
    }

    private void toggleLineComment(Document doc) {
        TextPosition caret = doc.caret();
        String line = doc.buffer().line(caret.line());
        String trimmed = line.stripLeading();
        int indent = line.length() - trimmed.length();
        if (trimmed.startsWith("//")) {
            int remove = trimmed.startsWith("// ") ? 3 : 2;
            doc.replace(TextRange.of(caret.line(), indent, caret.line(), indent + remove), "");
        } else {
            doc.replace(TextRange.at(new TextPosition(caret.line(), indent)), "// ");
        }
        doc.moveCaretTo(new TextPosition(Math.min(caret.line() + 1, doc.buffer().lineCount() - 1), caret.column()));
    }

    private void requestQuit() {
        long unsaved = editors.stream().filter(e -> e.document.isModified()).count();
        if (unsaved > 0 && !confirmQuit) {
            confirmQuit = true;
            showNotice(unsaved + (unsaved == 1 ? " file has" : " files have") + " unsaved changes. Press Ctrl+Q again to quit without saving.");
            return;
        }
        quit.run();
    }

    private void showNotice(String text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 4000;
    }

    private OpenEditor activeEditor() {
        return editors.isEmpty() ? null : editors.get(active);
    }

    // ---- drawing -----------------------------------------------------------------------

    /**
     * Lays the screen out the way IntelliJ's New UI does: main toolbar on top, tool window
     * stripes on both sides, project tree left, structure right, problems at the bottom,
     * status bar last. Widths follow the window size, as IntelliJ's default proportions do.
     */
    public void render(Frame frame) {
        Buffer buffer = frame.buffer();
        screen = frame.area();
        Draw.fill(buffer, screen, Theme.PANEL);
        if (screen.width() < 60 || screen.height() < 12) {
            Draw.text(buffer, 1, 0, screen.right(), "Make the window larger to use Ayb.", Theme.MUTED);
            return;
        }
        if (treeWidth < 0) {
            treeWidth = Math.clamp(screen.width() * 21 / 100, 26, 48);
        }

        toolbarArea = new Rect(screen.left(), screen.top(), screen.width(), 1);
        renderToolbar(buffer);
        statusArea = new Rect(screen.left(), screen.bottom() - 1, screen.width(), 1);

        int top = screen.top() + 1;
        int contentHeight = screen.height() - 2;
        stripeArea = new Rect(screen.left(), top, STRIPE_WIDTH, contentHeight);
        rightStripeArea = new Rect(screen.right() - STRIPE_WIDTH, top, STRIPE_WIDTH, contentHeight);
        renderStripes(buffer);

        int left = stripeArea.right() + 1;
        int right = rightStripeArea.left() - 1;
        Draw.verticalLine(buffer, stripeArea.right(), top, top + contentHeight, Theme.BORDER);
        Draw.verticalLine(buffer, rightStripeArea.left() - 1, top, top + contentHeight, Theme.BORDER);

        int problemsHeight = showBottom ? Math.clamp(contentHeight * 30 / 100, 6, contentHeight / 2) : 0;
        int mainHeight = contentHeight - problemsHeight;

        int structureWidth = showStructure && screen.width() >= 120 ? Math.clamp(screen.width() * 18 / 100, 24, 44) : 0;
        if (showStructure && structureWidth > 0) {
            structureArea = new Rect(right - structureWidth, top, structureWidth, mainHeight);
            right = structureArea.left() - 1;
            Draw.verticalLine(buffer, right, top, top + mainHeight, Theme.BORDER);
        } else {
            structureArea = Rect.ZERO;
        }

        if (showTree) {
            int width = Math.min(treeWidth, right - left - 30);
            treeArea = new Rect(left, top, width, mainHeight);
            left = treeArea.right() + 1;
            Draw.verticalLine(buffer, treeArea.right(), top, top + mainHeight, Theme.BORDER);
        } else {
            treeArea = Rect.ZERO;
        }
        editorArea = new Rect(left, top, Math.max(1, right - left), mainHeight);
        bottomArea = showBottom ? new Rect(stripeArea.right() + 1, top + mainHeight, rightStripeArea.left() - stripeArea.right() - 2, problemsHeight) : Rect.ZERO;

        boolean popupOpen = search != null;
        if (showTree) {
            tree.render(buffer, treeArea, focus == Focus.TREE && !popupOpen);
        }
        OpenEditor editor = activeEditor();
        editorView.render(frame, editorArea, editors, active, focus == Focus.EDITOR && !popupOpen && completion == null);
        if (!structureArea.isEmpty()) {
            if (editor != null && focus != Focus.STRUCTURE) {
                structure.follow(editor.document.caret());
            }
            structure.render(buffer, structureArea, focus == Focus.STRUCTURE && !popupOpen, editor != null);
        }
        if (showBottom && bottom == Bottom.RUN) {
            runView.render(buffer, bottomArea, runs.session(), runs.isRunning(), focus == Focus.RUN && !popupOpen);
        } else if (showBottom) {
            problems.render(buffer, bottomArea, focus == Focus.PROBLEMS && !popupOpen);
        }

        statusBar.render(buffer, statusArea, project.root(), editor == null ? null : editor.document.file(), status,
                editor == null ? null : editor.document.caret(),
                editor == null ? "\n" : editor.document.buffer().lineSeparator());
        if (!notice.isEmpty()) {
            renderNotice(buffer);
        }

        if (completion != null && editor != null) {
            editorView.caretCell(editor).ifPresent(cell -> {
                completion.render(buffer, screen, cell[0], cell[1]);
                frame.setCursorPosition(cell[0], cell[1]);
            });
        }
        if (search != null) {
            int[] cursor = search.render(buffer, screen);
            frame.setCursorPosition(cursor[0], cursor[1]);
        }
    }

    /** Main toolbar: project badge and name, branch, and the search button on the right. */
    private void renderToolbar(Buffer buffer) {
        Style base = Style.create().fg(Theme.GRAY12).bg(Theme.GRAY2);
        Draw.fill(buffer, toolbarArea, base);
        int y = toolbarArea.top();
        int x = toolbarArea.left() + 2;
        x = Draw.text(buffer, x, y, toolbarArea.right(), " " + initials(project.name()) + " ",
                Style.create().fg(Theme.WHITE).bg(badgeColor(project.name())).bold()) + 1;
        x = Draw.text(buffer, x, y, toolbarArea.right(), project.name(), base.bold());
        if (branch != null) {
            x = Draw.text(buffer, x + 4, y, toolbarArea.right(), Icons.BRANCH + " " + branch, base.fg(Theme.GRAY10));
        }
        int sx = toolbarArea.right() - 4;
        searchButton = new Rect(sx - 1, y, 3, 1);

        // Run widget: the configuration name, then Run and Stop, as in IntelliJ's main toolbar.
        OpenEditor editor = activeEditor();
        String configuration = editor != null && editor.mainClass().isPresent() ? editor.mainClass().get().simpleName()
                : runs.lastConfiguration() != null ? runs.lastConfiguration().name() : "";
        int stopX = sx - 4;
        int runX = stopX - 3;
        stopWidget = new Rect(stopX - 1, y, 3, 1);
        runWidget = new Rect(runX - 1 - Draw.width(configuration) - 2, y, Draw.width(configuration) + 5, 1);
        if (!configuration.isEmpty()) {
            Draw.text(buffer, runX - Draw.width(configuration) - 2, y, toolbarArea.right(), configuration, base.fg(Theme.GRAY10));
        }
        buffer.set(runX, y, new Cell(Icons.RUN, base.fg(configuration.isEmpty() ? Theme.GRAY7 : Theme.GREEN)));
        buffer.set(stopX, y, new Cell(Icons.STOP, base.fg(runs.isRunning() ? Theme.RED : Theme.GRAY7)));
        buffer.set(sx, y, new Cell(Icons.SEARCH, base.fg(search != null ? Theme.WHITE : Theme.GRAY10)));
    }

    /** Left stripe: Project and Search on top, Problems at the bottom. Right stripe: Structure. */
    private void renderStripes(Buffer buffer) {
        Draw.fill(buffer, stripeArea, Theme.PANEL);
        Draw.fill(buffer, rightStripeArea, Theme.PANEL);
        stripeButton(buffer, stripeArea, stripeArea.top() + 1, Icons.PROJECT, showTree);
        stripeButton(buffer, stripeArea, stripeArea.top() + 3, Icons.SEARCH, search != null);
        long errors = problems.count(Diagnostic.Severity.ERROR);
        int problemsY = stripeArea.bottom() - 2;
        stripeButton(buffer, stripeArea, problemsY, Icons.PROBLEMS, showBottom && bottom == Bottom.PROBLEMS);
        stripeButton(buffer, stripeArea, problemsY - 2, Icons.RUN, showBottom && bottom == Bottom.RUN);
        if (errors > 0 && !(showBottom && bottom == Bottom.PROBLEMS)) {
            buffer.set(stripeArea.left() + 2, problemsY - 1, new Cell("•", Style.create().fg(Theme.RED).bg(Theme.GRAY2)));
        }
        stripeButton(buffer, rightStripeArea, rightStripeArea.top() + 1, Icons.STRUCTURE, showStructure);
    }

    /** A tool window button: highlighted with the accent background while its window is open. */
    private void stripeButton(Buffer buffer, Rect stripe, int y, String glyph, boolean on) {
        if (y < stripe.top() || y >= stripe.bottom()) {
            return;
        }
        Style style = on ? Style.create().fg(Theme.WHITE).bg(Theme.BLUE) : Style.create().fg(Theme.GRAY10).bg(Theme.GRAY2);
        int x = stripe.left() + (stripe.width() - 3) / 2;
        Draw.text(buffer, x, y, stripe.right(), " " + glyph + " ", style);
    }

    private void renderNotice(Buffer buffer) {
        int width = Math.min(Draw.width(notice) + 4, screen.width() - 4);
        Rect area = new Rect(screen.right() - width - STRIPE_WIDTH - 2, statusArea.top() - 2, width, 1);
        Style style = Style.create().fg(Theme.GRAY12).bg(Theme.GRAY3);
        Draw.fill(buffer, area, style);
        Draw.ellipsized(buffer, area.left() + 2, area.top(), area.right() - 1, notice, style);
    }

    /** Two letters for the project badge, like IntelliJ's: "ayb-demo" becomes "AD". */
    private static String initials(String name) {
        String[] words = name.split("[-_ .]+");
        if (words.length >= 2 && !words[0].isEmpty() && !words[1].isEmpty()) {
            return (words[0].substring(0, 1) + words[1].substring(0, 1)).toUpperCase();
        }
        return name.substring(0, Math.min(2, name.length())).toUpperCase();
    }

    private static dev.tamboui.style.Color badgeColor(String name) {
        dev.tamboui.style.Color[] palette = {
                dev.tamboui.style.Color.hex("#3574F0"), dev.tamboui.style.Color.hex("#5FAD65"),
                dev.tamboui.style.Color.hex("#C77DBB"), dev.tamboui.style.Color.hex("#E08855"),
                dev.tamboui.style.Color.hex("#2AACB8"), dev.tamboui.style.Color.hex("#D6AE58")};
        return palette[Math.floorMod(name.hashCode(), palette.length)];
    }

    // ---- helpers -----------------------------------------------------------------------

    private static String shortPath(Path path) {
        String home = System.getProperty("user.home");
        String text = path.toString();
        return text.startsWith(home) ? "~" + text.substring(home.length()) : text;
    }

    /** The current git branch, read straight from .git/HEAD; null outside a git repository. */
    private static String readBranch(Path root) {
        Path head = root.resolve(".git/HEAD");
        try {
            String ref = Files.readString(head).strip();
            return ref.startsWith("ref: refs/heads/") ? ref.substring("ref: refs/heads/".length()) : ref.substring(0, Math.min(7, ref.length()));
        } catch (IOException e) {
            return null;
        }
    }
}
