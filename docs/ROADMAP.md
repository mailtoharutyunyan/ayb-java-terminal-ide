# Ayb roadmap

Where the project stands, how to pick it up again, and every step still ahead. Each stage
ends with the same check: unit tests, `-Pintegration` against real jdtls, `tools/e2e/run.sh`
extended with the new feature, a Ghostty screenshot compared with IntelliJ, then a commit.

## Picking up again

```bash
export JAVA_HOME=~/Library/Java/JavaVirtualMachines/jdk-25.0.4.1+1/Contents/Home   # default java here is 21
cd ~/Desktop/Ayb
./mvnw package                      # build + unit tests (core, lsp, tui)
./mvnw verify -Pintegration         # also the tests that start a real jdtls (~3 min the first time)
tools/e2e/run.sh                    # drives the real app in tmux: keys, mouse, jdtls, run
bin/ayb ~/Desktop/ayb-demo          # try it; Playground.java has a deliberate compile error
```

Screenshots for design review: start the app in tmux, open a Ghostty window with
`tmux attach -t <session>`, then `screencapture -l <window id>` (window id from the
CoreGraphics window list — the largest new Ghostty window).

Rules that stay in force:
- No JetBrains code, icons, files or dependencies. IntelliJ sources may be read to learn
  behaviour, which we then write ourselves. Colours are matched by value only.
- Commits as Arayik Harutyunyan <mailtoharutyunyan@gmail.com>, no co-author lines.
- Plain, human-readable code; every feature verified in the real terminal before it is done.

## Done

**v0.1** — IntelliJ New UI layout (toolbar, both tool window stripes, project tree, tabs,
structure, problems, breadcrumbs, status bar path), Java highlighting, editing with undo,
selection and clipboard, live diagnostics, completion, go to definition, search everywhere,
mouse everywhere.

**v0.2** — Run: ▶ in the gutter, Ctrl+R, toolbar run widget, build through jdtls and run
`java` with the runtime class path, Run tool window with Rerun/Stop, ANSI colours and
stack-trace links.

## v0.3 — everyday editing

| # | Step | How | Done when |
|---|---|---|---|
| 1 | Quick documentation | `textDocument/hover` → popup with Markdown rendered as styled text; F1, and after 600 ms of mouse hover | hover over `List` shows its Javadoc |
| 2 | Find in file | Ctrl+F bar above the editor, all matches highlighted, Enter / Shift+Enter next and previous, match count, case and word toggles | e2e finds "catalogue" 6 times in Main.java |
| 3 | Replace in file | second field in the find bar; keys TBD (Ctrl+R is Run, Ctrl+H is Backspace in terminals) | replace all and undo in one step |
| 4 | Rename | Shift+F6 → inline field at the caret → `textDocument/rename` → apply the `WorkspaceEdit` to open and closed files, one undo step per file | renaming `Catalogue` updates every file and the tree |
| 5 | Find usages | Alt+F7 / Ctrl+Alt+F7 equivalent → `textDocument/references` → Find tool window grouped by file, preview line | lists the 3 uses of `lend` |
| 6 | Recent files | Ctrl+E popup like IntelliJ: recent files list + tool windows column | reopening via keyboard only |
| 7 | Navigate back / forward | caret history across files; keys TBD (Ctrl+[ is Escape) | jump to definition and back |
| 8 | Parameter info | `textDocument/signatureHelp` inside `(` , shown above the caret | shows `lend(String isbn, String reader)` |
| 9 | Go to line | Ctrl+L dialog `line:column` | |
| 10 | Reformat / optimize imports | `textDocument/formatting`; `java/organizeImports` via jdtls | Ctrl+Alt+L-like key TBD |

## v0.4 — run configurations

| # | Step | How |
|---|---|---|
| 1 | Program input | a text field at the bottom of the Run console writes to the process stdin (today stdin is closed) |
| 2 | Program arguments, VM options, environment | per-configuration settings stored in `.ayb/run.json` in the project (git-ignorable) |
| 3 | Configuration list | toolbar widget becomes a dropdown: recent configurations, Edit…, Delete |
| 4 | JUnit | download the vscode-java-test server bundle from open-vsx (pin version + SHA-256) into `bundles`; `vscode.java.test.findTestTypesAndMethods` for gutter ▶ on test classes and methods; `junit.argument` to build the launch; a Test tree (passed / failed / ignored, durations, failure diff) |
| 5 | Spring Boot | detect `@SpringBootApplication`; run like any main; show the leaf icon on the configuration; Ctrl+R restarts |
| 6 | Maven / Gradle tool window | list lifecycle goals and tasks; run them in the Run window (`./mvnw` / `./gradlew` in the project root) |
| 7 | Several runs at once | one Run tab per configuration, each with its own Stop |

## v0.5 — debugger

| # | Step | How |
|---|---|---|
| 1 | java-debug bundle | `com.microsoft.java.debug.plugin` 0.53.1 from Maven Central (pin + SHA-256) passed in `initializationOptions.bundles` |
| 2 | Breakpoints | click left of the line numbers or Ctrl+F8; red dot; persist per project |
| 3 | Debug session | `vscode.java.resolveMainClass` → `resolveClasspath` → `startDebugSession` returns a port → DAP over a socket with `org.eclipse.lsp4j.debug` |
| 4 | Debug tool window | frames, variables (tree, lazy), watches, console; current line highlighted in the editor |
| 5 | Stepping | F8 over, F7 into, Shift+F8 out, F9 resume, Ctrl+F2 stop; inline values at the end of lines |
| 6 | Evaluate expression | Alt+F8-like popup → DAP `evaluate` |
| 7 | Hot swap | apply changed classes after save when the JVM allows it |

## v0.6 — code actions and refactoring

| # | Step | How |
|---|---|---|
| 1 | Quick fixes and intentions | `textDocument/codeAction` at the caret → popup; the IntelliJ key is Alt+Enter, terminal key TBD (Alt needs Option-as-Alt) |
| 2 | Generate | constructor, getters/setters, `equals`/`hashCode`, `toString`, override — jdtls `java/*` prompt requests |
| 3 | Extract | method, variable, constant, field — `java/getRefactorEdit` with selection |
| 4 | Inline, move, change signature | where jdtls supports them |
| 5 | Surround with / live templates | our own small template set (`sout`, `psvm`, `fori`, `iter`) written from scratch |

## v0.7 — git

| # | Step | How |
|---|---|---|
| 1 | File status | JGit status → tree and tab name colours (added green, modified blue, untracked red) |
| 2 | Gutter change markers | diff of buffer vs HEAD with our own line diff; click shows the old lines |
| 3 | Commit tool window | changed files with checkboxes, message, Commit / Amend; identity from repo config |
| 4 | Diff viewer | side by side, word-level highlights |
| 5 | Branches | toolbar branch widget becomes a popup: checkout, new branch, pull, push |
| 6 | Blame | annotate in the gutter |

## v0.8 — terminal tool window

| # | Step | How |
|---|---|---|
| 1 | PTY | `openpty`/`fork`/`exec` through the Java 25 FFM API (no JetBrains pty4j) |
| 2 | VT parser | our own: cursor movement, erase, scroll regions, SGR, alternate screen, bracketed paste |
| 3 | Rendering and input | cells into the bottom panel; keys and mouse forwarded; scrollback |

## v0.9 — polish

- Real image icons via the Kitty graphics protocol with Unicode placeholders (needs work beyond TamboUI 0.6)
- ⌘ shortcuts through the kitty keyboard protocol when the terminal supports it
- Settings and keymap file (`~/.config/ayb/settings.json`), light theme
- Reload files changed outside Ayb (file watcher), confirm on conflicts
- Code folding, indent guides, right-click context menus, hover tooltips on icons
- Large files: rope buffer, incremental lexing, incremental `didChange`
- Multiple projects / modules, Gradle multi-project trees

## v1.0 — release

- GraalVM native image (one binary, fast start), Homebrew tap
- Public GitHub repository, licence choice, GitHub Actions running unit + integration tests
- README with GIFs recorded from the real app; versioned releases

## Keys still to decide

Terminals cannot deliver every IntelliJ shortcut. Known collisions, from TamboUI's parser
and the bytes terminals send:

| IntelliJ wants | Problem in a terminal | Current choice |
|---|---|---|
| ⌘ anything, double Shift | not sent to applications | Ctrl-based keys; kitty keyboard protocol later |
| Ctrl+J | same byte as Enter | Problems moved to Ctrl+G / Ctrl+6 |
| Ctrl+H, Ctrl+I, Ctrl+M | Backspace, Tab, Enter | avoid |
| Ctrl+[ | Escape | back/forward need another key |
| Alt+… | only with Option-as-Alt (off in this Ghostty) | keep as secondary keys |

## Technical debt

- `Workbench` is large (1,261 lines): split input routing, layout and the tool windows into
  their own controllers before v0.3 grows it further.
- Every keystroke sends the whole file in `didChange`; switch to incremental sync or debounce.
- Highlighting re-lexes the whole file after each edit; cache line states and stop early.
- `tools/e2e/run.sh` depends on `~/Desktop/ayb-demo`; give it its own fixture copied to a temp folder.
- No `LICENSE` file yet.
