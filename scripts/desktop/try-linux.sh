#!/usr/bin/env bash
# scripts/desktop/try-linux.sh: installs the .deb on a clean Ubuntu and uses it like a person would. For CI (a throwaway
# container, as root): it installs packages and edits /etc/hosts. Called by .github/workflows/desktop-build.yml.
#
#   scripts/desktop/try-linux.sh <new.deb> <new version> [<older.deb> <older version>]
#
# 1. Installs it: dependencies, menu entry, icon, who made it. 2. Starts it: the sign-in page, the made-up day, About; takes
# pictures. 3. With an older version: that one with its data first, then the update as the app does it, the data still there.
# 4. Removes it. ZenTask never talks to the real server here: its name leads to this machine, and nobody signs in.
set -euo pipefail

NEW="$(realpath "$1")"; VERSION="$2"; OLD="${3:+$(realpath "$3")}"; OLD_VERSION="${4:-}"
REPO="$(cd "$(dirname "$0")/../.." && pwd)"
SHOTS="${SHOTS:-$PWD/shots}"
APP=/opt/zentask/bin/ZenTask
ENTRY=/usr/share/applications/zentask-ZenTask.desktop
# Java takes the home folder from the user's entry, not from $HOME, and a CI container changes only the latter.
HOME="$(getent passwd "$(id -u)" | cut -d: -f6)"; export HOME
DATA="$HOME/.local/share/zentask"
mkdir -p "$SHOTS"
export DEBIAN_FRONTEND=noninteractive
unset JAVA_HOME

step() { echo; echo "==> $*"; }
ok()   { echo "    ok: $*"; }
fail() { echo "::error::$*"; exit 1; }
# Packages are quiet unless they fail.
apt()  { apt-get "$@" > /tmp/apt.log 2>&1 || { tail -40 /tmp/apt.log; return 1; }; }

step "A clean $(. /etc/os-release; echo "$PRETTY_NAME")"
# Both families: with the IPv4 line alone the name still had its real IPv6 address.
printf '%s zentask-api.vuhpquang.com\n' 127.0.0.1 ::1 >> /etc/hosts
server="$(for family in ahostsv4 ahostsv6; do getent $family zentask-api.vuhpquang.com || true; done | awk '{print $1}' | sort -u)"
[[ -n "$server" ]] && ! grep -vxq '127.0.0.1\|::1\|::ffff:127.0.0.1' <<< "$server" || fail "the real server is still within reach"
ok "the real server is out of reach"
apt update
# The menu of an Ubuntu desktop, which a bare container lacks.
apt install -y --no-install-recommends gnome-menus

check_installed() { # version
    step "What $1 put on the computer"
    [[ "$(dpkg-query -W -f '${Status} ${Version}' zentask)" == "install ok installed $1-1" ]] || fail "dpkg says: $(dpkg-query -W -f '${Status} ${Version}' zentask)"
    ok "zentask $1 is installed"
    local missing
    missing="$(find /opt/zentask -name '*.so*' -exec ldd {} + 2>/dev/null | grep 'not found' | sort -u || true)"
    # libjvm.so and its neighbours find each other through the launcher.
    missing="$(grep -v 'libjvm.so\|libjava.so\|libawt\|libjawt.so\|libnet.so\|libnio.so\|libverify.so\|libjli.so' <<< "$missing" || true)"
    [[ -z "$missing" ]] || fail "libraries the package doesn't ask for: $missing"
    ok "every library it needs came with it"
    [[ "$(dpkg-query -W -f '${Maintainer}' zentask)" == "Ha Phung Quang Vu <vuhpquang@gmail.com>" ]] || fail "maintainer: $(dpkg-query -W -f '${Maintainer}' zentask)"
    grep -Eq "^Copyright: © ([0-9]{4}–)?$(date +%Y) Ha Phung Quang Vu$" /opt/zentask/share/doc/copyright || fail "copyright: $(grep Copyright /opt/zentask/share/doc/copyright)"
    ok "$(grep '^Copyright:' /opt/zentask/share/doc/copyright)"
    [[ -f "$ENTRY" ]] || fail "no entry in the applications menu"
    grep -qx "Name=ZenTask" "$ENTRY" && grep -qx "Exec=$APP" "$ENTRY" && [[ -x "$APP" ]] || fail "the menu entry doesn't start ZenTask: $(cat "$ENTRY")"
    cmp -s "$(sed -n 's/^Icon=//p' "$ENTRY")" "$REPO/apps/desktop/src/main/resources/zentask.png" || fail "the menu entry has another icon"
    ok "menu entry with ZenTask's icon"
}

close_app() {
    wmctrl -c ZenTask
    for _ in $(seq 20); do kill -0 "$APP_PID" 2>/dev/null || { wait "$APP_PID" || true; ok "closes when its window is closed"; return; }; sleep 1; done
    import -window root "$SHOTS/not-closed.png"
    kill -QUIT "$APP_PID"; sleep 2; tail -n +1 "$SHOTS"/*.log | sed -n '/Full thread dump/,$p' # What it is waiting for.
    fail "still running 20 s after its window was closed"
}

has_window() { grep -q ' ZenTask$' <<< "$(wmctrl -l)"; }

start_app() { # picture, then the environment
    local name="$1"; shift
    env "$@" "$APP" > "$SHOTS/$name.log" 2>&1 & APP_PID=$!
    for _ in $(seq 60); do
        has_window && break
        kill -0 "$APP_PID" 2>/dev/null || { cat "$SHOTS/$name.log"; fail "$name: ZenTask ended without a window"; }
        sleep 1
    done
    has_window || { cat "$SHOTS/$name.log"; fail "$name: no window after a minute"; }
    sleep 6
    import -window root "$SHOTS/$name.png"
    # An empty window has a handful of colours, a drawn one hundreds.
    local colours; colours="$(identify -format '%k' "$SHOTS/$name.png")"
    (( colours > 200 )) || fail "$name: the window is empty ($colours colours)"
    # No graphics card here: it says so and draws without one.
    ! grep -v 'RenderException: Cannot create Linux GL context' "$SHOTS/$name.log" | grep "Exception\|Error:" || { cat "$SHOTS/$name.log"; fail "$name: errors while running"; }
    ok "$name: the window is up ($colours colours)"
}

titles() { # database
    python3 - "$1" <<'PY'
import json, sqlite3, sys
rows = sqlite3.connect(sys.argv[1]).execute("SELECT fields FROM record WHERE entity = 'task'").fetchall()
print("\n".join(sorted(json.loads(r[0])["title"] for r in rows)))
PY
}

if [[ -n "$OLD" ]]; then
    step "An older version first: $OLD_VERSION"
    if ! apt install -y --no-install-recommends "$OLD"; then
        # Up to 1.0.0 the package asked for names only Ubuntu 24.04 has.
        [[ "$OLD_VERSION" == 0.* || "$OLD_VERSION" == 1.0.0 ]] || fail "$OLD_VERSION can't be installed here"
        echo "    $OLD_VERSION can't be installed here, as known: trying $VERSION alone"
        apt install -y -f
        OLD=""
    fi
fi

if [[ -z "$OLD" ]]; then
    step "Installing $VERSION"
    apt install -y --no-install-recommends "$NEW"
    check_installed "$VERSION"
fi

step "A screen to look at"
apt install -y --no-install-recommends xvfb openbox wmctrl x11-utils imagemagick desktop-file-utils python3
export DISPLAY=:9
Xvfb :9 -screen 0 1440x900x24 > /dev/null 2>&1 & XVFB=$!
sleep 2
openbox > /dev/null 2>&1 & OPENBOX=$!
trap 'kill $OPENBOX $XVFB 2>/dev/null || true' EXIT
sleep 1

if [[ -n "$OLD" ]]; then
    step "Data of $OLD_VERSION"
    seed=(env ZENTASK_DESKTOP_PREVIEW=1 ZENTASK_DESKTOP_SNAPSHOT=/tmp/old-shots)
    rm -rf /tmp/zentask-preview
    "${seed[@]}" "$APP" > "$SHOTS/old.log" 2>&1 || true
    if [[ ! -s /tmp/zentask-preview/preview.db ]]; then
        # Up to 1.0.0 the installed app never started (no java.sql): the same code on a whole Java makes its data.
        [[ "$OLD_VERSION" == 0.* || "$OLD_VERSION" == 1.0.0 ]] || { cat "$SHOTS/old.log"; fail "$OLD_VERSION doesn't start"; }
        echo "    $OLD_VERSION doesn't start by itself, as known: running it on a whole Java"
        apt install -y --no-install-recommends openjdk-17-jre
        "${seed[@]}" java -Dskiko.library.path=/opt/zentask/lib/app -cp '/opt/zentask/lib/app/*' com.vuhpquang.zentask.desktop.MainKt > "$SHOTS/old.log" 2>&1
        apt purge -y openjdk-17-jre openjdk-17-jre-headless
    fi
    mkdir -p "$DATA"
    for f in /tmp/zentask-preview/preview.db*; do cp "$f" "$DATA/zentask.db${f#/tmp/zentask-preview/preview.db}"; done
    titles "$DATA/zentask.db" > /tmp/before.txt
    [[ "$(wc -l < /tmp/before.txt)" -ge 8 ]] || fail "$OLD_VERSION left no tasks"
    ok "$(wc -l < /tmp/before.txt) tasks made by $OLD_VERSION"

    step "Updating $OLD_VERSION to $VERSION as the app does it"
    sh -c "$(cat "$REPO/apps/desktop/src/main/resources/install-update.sh")" zentask-install "$NEW" "$(sha256sum "$NEW" | cut -d' ' -f1)" > /tmp/update.log 2>&1 || { tail -40 /tmp/update.log; fail "the update failed"; }
    check_installed "$VERSION"
    wrong="$(printf '0%.0s' $(seq 64))"
    ! sh -c "$(cat "$REPO/apps/desktop/src/main/resources/install-update.sh")" zentask-install "$NEW" "$wrong" > /dev/null 2>&1 || fail "a file with another checksum was installed"
    ok "a file with another checksum is refused"
fi

step "Starting it"
desktop-file-validate "$ENTRY" || fail "the menu entry isn't valid"
start_app first-start
[[ -s "$DATA/zentask.db" ]] || fail "no database in $DATA"
# A dock puts the window under the menu entry only when both name the same class.
class="$(xprop -name ZenTask WM_CLASS | sed 's/.*, "\(.*\)"/\1/')"
grep -qx "StartupWMClass=$class" "$ENTRY" || fail "the window's class is $class, the menu entry says $(grep StartupWMClass "$ENTRY")"
grep -q "Icon (" <<< "$(xprop -name ZenTask _NET_WM_ICON)" || fail "the window has no icon"
ok "the window belongs to the menu entry and has an icon"
close_app
start_app about ZENTASK_DESKTOP_PREVIEW=1 ZENTASK_DESKTOP_OPEN=about
close_app
if [[ -n "$OLD" ]]; then
    start_app today-after-update ZENTASK_DESKTOP_PREVIEW=1 ZENTASK_DESKTOP_DATA_DIR="$DATA"
    close_app
    titles "$DATA/zentask.db" | diff /tmp/before.txt - || fail "the update changed the tasks"
    ok "all $(wc -l < /tmp/before.txt) tasks of $OLD_VERSION are still there"
else
    start_app today ZENTASK_DESKTOP_PREVIEW=1
    close_app
fi

step "Removing it"
apt remove -y zentask
[[ ! -e /opt/zentask ]] || fail "left behind: $(find /opt/zentask | head)"
[[ ! -e "$ENTRY" ]] || fail "the menu entry stayed"
[[ -s "$DATA/zentask.db" ]] || fail "the person's data went too"
ok "gone, with the menu entry; the person's data stays"
echo; echo "ZenTask $VERSION passed."
