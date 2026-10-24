# Ayb — specification and roadmap

## Goal

An IntelliJ-like Java IDE inside the terminal: the familiar layout (tool stripe, project
tree, editor tabs, gutter, tool windows, status bar), usable with mouse and keyboard, with
Eclipse-grade code intelligence from jdtls.

## Look

Follows IntelliJ IDEA's New UI dark theme so it feels familiar: the grey scale from `#1E1F22`
(editor) to `#DFE1E5` (text), `#2B2D30` tool windows, `#3574F0` accent for the open tool
window and the active tab underline, `#2E436E` focused selection, and the editor colours of
its dark scheme. Layout: main toolbar, tool window stripes on both sides, project tree left,
structure right, problems bottom, breadcrumbs under the code, file path in the status bar.
Colours are matched by value; no JetBrains code, icons or files are used.

## v0.1 — done

- Open a Maven or Gradle project; project tree with source/test/resource roots and
  compact middle packages; Nerd Font icons
- Tabs; editor with Java highlighting, line numbers, error marks and underlines
- Editing: typing, auto-indent, undo/redo, selection with Shift and the mouse, word
  selection, copy/cut/paste, duplicate line, line comments, save
- jdtls: live diagnostics, completion, go to definition, workspace class search
- Search everywhere (files and classes) with camel-hump matching
- Structure tool window and breadcrumbs from the file outline; problems widget in the editor corner
- Problems tool window grouped by file; status bar with the file path, caret, line endings, server state
- Mouse: click, drag, double-click, wheel, tabs, resizable tree

## v0.2 — done

- Run: ▶ in the gutter next to `main` and its class, Ctrl+R, run widget in the toolbar
- Builds through jdtls (`java/buildWorkspace`) and runs `java` with the project's runtime
  class path (`java.project.getClasspaths`) — no Maven start-up per run
- Run tool window: Rerun and Stop, ANSI colours, `File.java:42` links in stack traces
- Programs read no standard input yet (they see end of file)

## Next

The detailed, step-by-step plan is in [ROADMAP.md](ROADMAP.md).

| Version | Scope |
|---|---|
| v0.3 | Hover documentation, find in file, rename (Shift+F6), recent files; JUnit and Spring Boot run configurations; program input |
| v0.4 | Debugger through java-debug (breakpoints, stepping, variables, evaluate) |
| v0.5 | Quick fixes (Alt+Enter), Generate, extract method/variable, organize imports, reformat |
| v0.6 | Git: changes, diff, blame, commit (JGit) |
| v0.7 | Embedded terminal (own VT parser, PTY through Java FFM) |
| v0.8 | Kitty image icons with Unicode placeholders; Cmd shortcuts via the kitty keyboard protocol |
| v1.0 | GraalVM native binary, Homebrew formula, settings and keymap file |
