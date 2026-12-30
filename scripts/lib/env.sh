# Sourced by every script: strict mode, arm64 JDK 17, repo root, helpers.
set -euo pipefail
JAVA_HOME="$(/usr/libexec/java_home -v 17 -a arm64 2>/dev/null || /usr/libexec/java_home -v 17)"
export JAVA_HOME
ZT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")/../.." && pwd)"
export ZT_ROOT
cd "$ZT_ROOT"

die()  { echo "error: $*" >&2; exit 1; }
step() { echo; echo "==> $*"; }

# Release scripts call this after a real publish: the release lives on GitHub, so this Mac keeps no build cache (the
# next build starts clean). Each script also removes its own build/ZenTask-* files. Never after PUBLISH=0: those files
# are uploaded later.
clean_build_cache() {
    step "Removing the local build"
    rm -rf build/DerivedData build/ZenTask.app shared/build server/build \
        apps/android/build apps/wear/build apps/desktop/build || true
}
