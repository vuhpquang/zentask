#!/usr/bin/env bash
# Fails unless a signed widget extension has exactly the sandbox it needs: it reads ZenTask's folder and writes only
# into widget-inbox/ (what is pressed on a widget; the app is the only one that writes the database).
#   scripts/lib/check-widget-sandbox.sh path/to/ZenTaskWidget.appex
set -euo pipefail

ext="$1"
prefix="com.apple.security.temporary-exception"
support="/Library/Application Support"
plist="$(mktemp -t widget-entitlements)"
trap 'rm -f "$plist"' EXIT
fail() { echo "$(basename "$ext"): $*" >&2; exit 1; }

codesign -d --entitlements - --xml "$ext" > "$plist" 2>/dev/null
[[ -s "$plist" ]] || fail "has no entitlements"
[[ "$(/usr/libexec/PlistBuddy -c 'Print :com.apple.security.app-sandbox' "$plist" 2>/dev/null)" == "true" ]] || fail "lost its sandbox entitlement"

# The folders of a key, one per line.
folders() { /usr/libexec/PlistBuddy -c "Print :$prefix.files.home-relative-path.$1" "$plist" 2>/dev/null | sed -e '1d;$d' -e 's/^ *//'; }
[[ "$(folders read-only)" == "$support/ZenTask/"$'\n'"$support/ZenTask-dev/" ]] || fail "should read ZenTask's folder and nothing else, has: $(folders read-only)"
[[ "$(folders read-write)" == "$support/ZenTask/widget-inbox/"$'\n'"$support/ZenTask-dev/widget-inbox/" ]] \
    || fail "should write into widget-inbox/ and nowhere else, has: $(folders read-write)"
extra="$(plutil -p "$plist" | grep -o "\"$prefix[^\"]*\"" | grep -v -e "home-relative-path.read-only\"" -e "home-relative-path.read-write\"" || true)"
[[ -z "$extra" ]] || fail "has more exceptions than it needs: $extra"
