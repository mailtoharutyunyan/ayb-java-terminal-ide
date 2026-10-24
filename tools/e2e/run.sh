#!/usr/bin/env bash
# End-to-end check of ayb through a real terminal (tmux): real key bytes, real mouse escapes, real jdtls.
set -u
T=ayb-e2e
pass=0; fail=0
screen() { tmux capture-pane -t $T -p; }
wait_for() { # text timeout-seconds
  for ((i = 0; i < $2 * 4; i++)); do screen | grep -qF -- "$1" && return 0; sleep 0.25; done; return 1; }
check() { # description text [timeout]
  if wait_for "$2" "${3:-5}"; then echo "PASS  $1"; pass=$((pass + 1)); else echo "FAIL  $1  (no '$2' on screen)"; fail=$((fail + 1)); screen | sed 's/^/      | /' | head -50; fi; }
check_absent() { sleep 0.6; if screen | grep -qF -- "$2"; then echo "FAIL  $1  ('$2' still on screen)"; fail=$((fail + 1)); else echo "PASS  $1"; pass=$((pass + 1)); fi; }
keys() { tmux send-keys -t $T "$@"; sleep 0.25; }
text() { tmux send-keys -t $T -l "$1"; sleep 0.25; }
# SGR mouse: button;x;y with 1-based cells. M = press, m = release.
click() { local x=$(($1 + 1)) y=$(($2 + 1)); tmux send-keys -t $T -l $'\e'"[<0;$x;${y}M"; tmux send-keys -t $T -l $'\e'"[<0;$x;${y}m"; sleep 0.1; }
cell_of() { # text [skip-rows] -> "x y" of its first occurrence (0-based cells; each code point is one cell here)
  screen | python3 -c 'import sys
needle, skip = sys.argv[1], int(sys.argv[2])
for y, line in enumerate(sys.stdin.read().split("\n")):
    if y >= skip and needle in line:
        print(len(line[:line.index(needle)]), y); break' "$1" "${2:-0}"; }
open_file() { keys C-p; text "$1"; keys Tab; keys Tab; keys Enter; }   # the Files tab opens the file itself, at line 1

tmux kill-session -t $T 2>/dev/null
tmux new-session -d -s $T -x 180 -y 48 "COLORTERM=truecolor $HOME/Desktop/Ayb/bin/ayb $HOME/Desktop/ayb-demo src/main/java/dev/demo/library/Main.java"
check "starts and opens Main.java" "Main.java" 20
check "Java server becomes ready" "Java" 120
sleep 3

# Search everywhere
keys C-p
check "Ctrl+P opens search" "Type to search"
text "loan"
check "search finds LoanService.java" "LoanService.java"
keys Enter
check "Enter opens LoanService in a tab" "class LoanService" 5

# Open Playground through search, then edit
open_file "playground"
check "Playground.java opens" "class Playground"
read -r px py < <(cell_of "System.out.println(books);" 2)
click $((px + 30)) $py; keys End
keys Enter; text "catalogue."
check "typing '.' opens completion" "available" 15
keys Escape
check_absent "Escape closes completion" "available()"
keys C-Space
check "Ctrl+Space opens completion" "available" 15
keys Escape

# Undo the edit so the file stays as it was (nothing is saved).
for i in 1 2 3; do keys C-z; done
check_absent "undo removes the typed text" "catalogue.$"

# Go to definition: caret on 'Catalogue' in line 11
open_file "playground"
read -r cx cy < <(cell_of "Catalogue catalogue" 2)
click $((cx + 2)) $cy
keys C-b
check "Ctrl+B jumps to Catalogue.java" "class Catalogue" 20

# Line comment (Ctrl+/ arrives as 0x1F) and undo it
keys C-_
check "Ctrl+/ comments the line" "// public class Catalogue" 3
keys C-z

# Problems panel
keys C-g
check "Ctrl+G shows Problems" "Project errors"
check "Problems lists Playground error" "Type mismatch" 10

# Mouse: double-click Main.java in the project tree
read -r mx my < <(cell_of "Main.java" 2)
if [[ -n "${mx:-}" ]]; then click $((mx + 2)) $my; click $((mx + 2)) $my; check "double-click in tree opens Main.java" "public class Main" 5; else echo "FAIL  Main.java not visible in tree"; fail=$((fail+1)); fi

# Mouse: click a tab
read -r tx ty < <(cell_of "LoanService.java" 1)
if [[ -n "${tx:-}" ]]; then click $((tx + 2)) $ty; check "clicking a tab switches to it" "class LoanService" 5; fi

# Run: Ctrl+R builds and runs Main, the Run tool window shows its output
open_file "main.java"
check "gutter shows a run marker next to main" $'\U000F040A' 5
keys C-r
check "Ctrl+R runs Main and shows its output" "Head First Java by Kathy Sierra" 60
check "Run shows the exit code" "Process finished with exit code 0" 30

# Quit: modified files ask for a second Ctrl+Q
keys C-q; keys C-q; sleep 1
if tmux has-session -t $T 2>/dev/null && screen | grep -q "ayb-demo"; then echo "FAIL  Ctrl+Q twice quits"; fail=$((fail+1)); else echo "PASS  Ctrl+Q quits"; pass=$((pass+1)); fi

screen > ${TMPDIR:-/tmp}/ayb-e2e-last.txt
echo "---- $pass passed, $fail failed"
