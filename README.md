# Ա ayb

A Java IDE that runs inside your terminal, laid out like IntelliJ IDEA's New UI: project tree,
editor tabs, structure, problems, run console, live compile errors, completion and go-to-definition —
with the mouse or the keyboard.

Ayb uses the Eclipse JDT Language Server (jdtls) for code intelligence and draws its
interface with [TamboUI](https://github.com/tamboui/tamboui). It has no JetBrains code or
dependencies.

## Requirements

- JDK 25 to build and run (`/usr/libexec/java_home -v 25` must find one on macOS)
- A terminal with truecolor and mouse support — developed in Ghostty
- A [Nerd Font](https://www.nerdfonts.com) as the terminal font, for file and folder icons

The first time you open a project, Ayb downloads jdtls 1.63.0 (about 50 MB, checked against
its SHA-256) into `~/Library/Caches/ayb`. Logs go to `~/Library/Logs/ayb`.

## Build and run

```bash
./mvnw package
bin/ayb ~/path/to/project                 # open a project
bin/ayb ~/path/to/project src/Main.java   # and open files right away
bin/ayb --no-java-server .                # edit without starting jdtls
```

Run the tests that start a real jdtls with `./mvnw verify -Pintegration`.

`tools/e2e/run.sh` drives the real app through tmux — key presses, mouse clicks and a live
jdtls — against the sample project in `~/Desktop/ayb-demo` and prints a pass/fail line per check.

## Keys

| Keys | Action |
|---|---|
| Ctrl+P | Search files and classes |
| Ctrl+T | Show or hide the project tree |
| Ctrl+G or Ctrl+6 | Show or hide problems |
| Ctrl+K | Show or hide the structure of the file |
| Ctrl+Space | Complete code (also opens after typing `.`) |
| Ctrl+B, F12, Ctrl+click | Go to definition |
| Ctrl+R, or click ▶ in the gutter | Run the file's main class (or repeat the last run) |
| Ctrl+F2 | Stop the running program |
| F2 | Next problem in the file |
| Ctrl+S | Save |
| Ctrl+Z / Ctrl+Y | Undo / redo |
| Ctrl+C / Ctrl+X / Ctrl+V | Copy / cut / paste (system clipboard; ⌘V also works) |
| Ctrl+D | Duplicate line |
| Ctrl+/ | Comment or uncomment line |
| Ctrl+W | Close tab |
| Ctrl+PageUp / Ctrl+PageDown | Previous / next tab |
| Ctrl+Q | Quit |

The mouse does what you expect: click to place the caret, drag to select, double-click to
select a word or open a file from the tree, scroll anywhere, click tabs and their close
buttons, drag the border between the tree and the editor to resize.

Terminals don't pass ⌘ shortcuts or a lone Shift to applications, so Ayb uses Ctrl-based
keys. Alt+1 and Alt+6 also toggle the tree and problems if your terminal sends Option as Alt
(Ghostty: `macos-option-as-alt = true`).

## Project layout

| Module | What it holds |
|---|---|
| `ayb-core` | Text buffer, editing and undo, Java lexer, fuzzy matcher, project model, language-service interface. No libraries. |
| `ayb-lsp` | jdtls download, launch and the LSP client (Eclipse LSP4J). |
| `ayb-tui` | The terminal interface: views, popups, theme, icons, input handling. |
| `ayb-app` | Command line entry point and wiring. |

See [docs/ROADMAP.md](docs/ROADMAP.md) for every step still ahead and how to pick the work up,
[docs/SPEC.md](docs/SPEC.md) for what each version contains, and [docs/adr](docs/adr) for design decisions.
