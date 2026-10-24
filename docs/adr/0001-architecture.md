# 1. Terminal UI on TamboUI, code intelligence from jdtls

Date: 2026-10-24 · Status: accepted

## Context

Ayb is an IntelliJ-like Java IDE that runs inside a terminal and must work with the mouse.
Writing Java code intelligence (parsing, type checking, completion, navigation) from scratch
would take years. The owner does not want any JetBrains code, icons or dependencies;
IntelliJ's open sources may be read to understand behaviour, which we then re-implement.

## Decision

- **Code intelligence:** Eclipse JDT Language Server (jdtls, EPL-2.0), the same engine behind
  VS Code's Java support. It is downloaded on first run and verified by SHA-256, not bundled.
- **Protocol client:** Eclipse LSP4J 1.0.0, the version jdtls itself uses.
- **Terminal UI:** TamboUI 0.6.0 for the terminal backend, event loop, mouse input and
  diff-based redraws. Ayb draws its own widgets directly into TamboUI's buffer so the look
  is fully under our control; TamboUI's text area lacks selection and mouse support, so the
  editor is our own.
- **Icons:** Nerd Font glyphs, one cell each. Image icons through the Kitty graphics
  protocol are deferred: TamboUI 0.6.0 has no Unicode placeholders and leaves stale images.
- **Modules:** dependencies point inward — `ayb-core` has none; `ayb-lsp` and `ayb-tui`
  depend only on `ayb-core`; `ayb-app` wires them together. The UI sees only the
  `LanguageService` interface, never LSP types.

## Consequences

- Completion, diagnostics and navigation match Eclipse/VS Code quality, not IntelliJ's
  inspections.
- jdtls needs a JDK 21+ to run; Ayb runs it on its own JDK 25.
- Keyboard shortcuts avoid ⌘ and lone Shift, which terminals do not pass to applications.
