#!/usr/bin/env bash
# check-private.sh: stop private data from reaching this public repo.
#
#   scripts/check-private.sh            check the staged tree (what the pre-commit hook runs)
#   scripts/check-private.sh --all      check every commit in history, every author and
#                                       committer, plus the working tree (run before a push)
#   add --require-private to fail when the private pattern list is missing (release use)
#
# Three layers:
#   1. gitleaks with .gitleaks.toml (secrets, tokens, keys, signing passwords)
#   2. generic patterns kept here: absolute machine paths, IPv4 addresses, e-mail
#      addresses, phone numbers, private keys, keystore files
#   3. a private pattern list kept OUTSIDE the repo (names, domains, hosts you never want
#      published). One extended regex per line, # for comments. Location:
#      $KW_PRIVATE_PATTERNS, else ~/.config/kimai-widget/private-patterns.txt
#      It lives outside git on purpose: a list of private words is itself private.
set -uo pipefail
cd "$(git rev-parse --show-toplevel)" || exit 2

MODE=staged; REQUIRE_PRIVATE=0
for a in "$@"; do
  case "$a" in
    --all) MODE=all ;;
    --require-private) REQUIRE_PRIVATE=1 ;;
    *) echo "unknown option: $a" >&2; exit 2 ;;
  esac
done

fail=0
say() { printf '%s\n' "$*" >&2; }
bad() { say "BLOCKED: $*"; fail=1; }

# Values allowed in public files: documentation domains, the Android emulator host,
# localhost, GitHub noreply, the build image's home directory, Apache licence URL.
ALLOW='example\.(com|org|net|invalid)|@users\.noreply\.github\.com|noreply@|127\.0\.0\.1|10\.0\.2\.2|0\.0\.0\.0|/home/builder|apache\.org/licenses'

GENERIC=(
  '(^|[^A-Za-z0-9_])/srv/'
  '(^|[^A-Za-z0-9_])/home/[a-z]'
  '(^|[^A-Za-z0-9_])/Users/[A-Za-z]'
  '[A-Za-z]:\\Users\\'
  '(^|[^0-9.])([0-9]{1,3}\.){3}[0-9]{1,3}([^0-9.]|$)'
  '[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}'
  '(^|[^0-9])\(?[2-9][0-9]{2}\)?[ .-][0-9]{3}[ .-][0-9]{4}([^0-9]|$)'
  '-----BEGIN [A-Z ]*PRIVATE KEY-----'
)

PRIV_FILE="${KW_PRIVATE_PATTERNS:-$HOME/.config/kimai-widget/private-patterns.txt}"
PRIVATE=()
if [ -r "$PRIV_FILE" ]; then
  while IFS= read -r line; do
    case "$line" in ''|'#'*) continue ;; esac
    PRIVATE+=("$line")
  done < "$PRIV_FILE"
elif [ "$REQUIRE_PRIVATE" = 1 ]; then
  bad "private pattern list not found ($PRIV_FILE); release checks need it"
else
  say "note: no private pattern list at $PRIV_FILE; running generic checks only"
fi

# Search text content. $1 = label, rest = git grep scope arguments.
# Matches are reported by file and line number only: the matched text may be private.
scan() {
  local label="$1"; shift
  local f=2; [ "$1" = "--cached" ] || [ "$1" = "--untracked" ] || f=3   # rev:file:line in history
  local p hits
  for p in "${GENERIC[@]}"; do
    hits=$(git grep -I -n -E -e "$p" "$@" -- . ':!scripts/check-private.sh' ':!.gitleaks.toml' ':!RELEASE-CHECKLIST.md' 2>/dev/null \
           | grep -v -i -E "$ALLOW" | cut -d: -f1-"$f" | sort -u)
    [ -n "$hits" ] && bad "$label: generic pattern #$(idx "$p") at"$'\n'"$hits"
  done
  for p in "${PRIVATE[@]}"; do
    hits=$(git grep -I -n -i -E -e "$p" "$@" -- . 2>/dev/null | cut -d: -f1-"$f" | sort -u)
    [ -n "$hits" ] && bad "$label: private pattern (line $(pidx "$p") of the list) at"$'\n'"$hits"
  done
}
idx()  { local i=0; for x in "${GENERIC[@]}"; do i=$((i+1)); [ "$x" = "$1" ] && { echo $i; return; }; done; }
pidx() { grep -n -F -x -- "$1" "$PRIV_FILE" | head -1 | cut -d: -f1; }

# Identity: author and committer names and e-mails must not be private.
check_ident() {
  local label="$1" ident="$2" p
  for p in "${PRIVATE[@]}"; do
    printf '%s' "$ident" | grep -q -i -E -e "$p" && bad "$label matches private pattern (line $(pidx "$p") of the list)"
  done
}

# Files that must never be tracked, whatever their content.
check_names() {
  local names
  names=$(grep -i -E '\.(jks|keystore|p12|pfx|pem|key|der|apk|aab|env)$|(^|/)(local|keystore|signing)\.properties$|(^|/)signing\.env$')
  [ -n "$names" ] && bad "files that must not be tracked:"$'\n'"$names"
}

# PNG metadata (text, EXIF, time chunks) can carry names, paths or devices.
check_png_meta() {
  command -v python3 >/dev/null || { say "note: python3 missing, PNG metadata not checked"; return; }
  local out
  out=$(python3 -I - "$@" <<'EOF'
import struct, sys
for f in sys.argv[1:]:
    try: d = open(f, 'rb').read()
    except OSError: continue
    i, found = 8, []
    while i + 8 <= len(d):
        n = struct.unpack('>I', d[i:i+4])[0]; t = d[i+4:i+8].decode('latin1')
        if t in ('tEXt', 'iTXt', 'zTXt', 'eXIf', 'tIME'): found.append(t)
        i += 12 + n
    if found: print(f"{f}: {','.join(sorted(set(found)))}")
EOF
)
  [ -n "$out" ] && bad "PNG files carry metadata chunks (strip them, e.g. optipng -strip all):"$'\n'"$out"
}

run_gitleaks() {
  if ! command -v gitleaks >/dev/null; then
    if [ "$REQUIRE_PRIVATE" = 1 ]; then bad "gitleaks is not installed"; else say "note: gitleaks not installed, secret scan skipped"; fi
    return
  fi
  if [ "$MODE" = all ]; then
    gitleaks git --no-banner --redact --config .gitleaks.toml . >&2 || bad "gitleaks found secrets in history"
    gitleaks dir --no-banner --redact --config .gitleaks.toml . >&2 || bad "gitleaks found secrets in the working tree"
  else
    gitleaks git --pre-commit --staged --no-banner --redact --config .gitleaks.toml . >&2 || bad "gitleaks found secrets in staged changes"
  fi
}

run_gitleaks
if [ "$MODE" = all ]; then
  revs=$(git rev-list --all 2>/dev/null)
  if [ -n "$revs" ]; then
    # shellcheck disable=SC2086
    scan "history" $revs
    while IFS= read -r ident; do check_ident "commit identity" "$ident"; done \
      < <(git log --all --format='%an <%ae>%n%cn <%ce>' | sort -u)
    git log --all --format='%ae%n%ce' | sort -u | grep -v -i -E "$ALLOW" | while read -r e; do
      say "note: commit e-mail not on the allow list (check it is meant to be public): $e"
    done
    git log --all --name-only --format= | sort -u | check_names
  fi
  scan "working tree" --untracked
  git ls-files | check_names
  # shellcheck disable=SC2046
  check_png_meta $(git ls-files '*.png')
else
  scan "staged" --cached
  check_ident "author" "$(git var GIT_AUTHOR_IDENT 2>/dev/null)"
  check_ident "committer" "$(git var GIT_COMMITTER_IDENT 2>/dev/null)"
  git diff --cached --name-only --diff-filter=ACMR | check_names
  # shellcheck disable=SC2046
  check_png_meta $(git diff --cached --name-only --diff-filter=ACMR -- '*.png')
fi

if [ "$fail" = 1 ]; then
  say "Fix the above, or if a match is a false positive, adjust the pattern; do not bypass with --no-verify."
  exit 1
fi
say "check-private: clean ($MODE)"
