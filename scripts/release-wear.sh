#!/usr/bin/env bash
# scripts/release-wear.sh — release the ZenTask Wear OS app (its own version line, apps/wear/VERSION).
#
#   scripts/release-wear.sh 0.1.0 notes.md     # notes from a Markdown file (user-facing, shown on GitHub)
#   DRY_RUN=1 scripts/release-wear.sh 0.1.0    # test + build + verify only, then undo the bump
#   PUBLISH=0 scripts/release-wear.sh 0.1.0    # commit + tag locally, no push / GitHub release (office)
#   SKIP_TESTS=1 ...                           # skip the watch's unit tests
#
# Steps: preflight → bump apps/wear/VERSION → tests → release APK → verify signer + version →
# commit + tag wear-vX.Y.Z → push main + GitHub release (NOT marked Latest, so the Mac and phone
# updaters, which read /releases/latest, never pick it) with ZenTask-Wear-X.Y.Z.apk attached.
# The watch's in-app updater looks for the newest wear-v* release (AppUpdates.parseTagged).
source "$(dirname "$0")/lib/env.sh"

REPO="vuhpquang/zentask"
BRANCH="main"
VERSION_FILE="apps/wear/VERSION"
PACKAGE="com.vuhpquang.zentask"
DRY_RUN="${DRY_RUN:-0}"
PUBLISH="${PUBLISH:-1}"
APKSIGNER="$(ls -d "${ANDROID_HOME:-$HOME/Library/Android/sdk}"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1)"
AAPT="$(dirname "$APKSIGNER")/aapt2"

VERSION="${1:-}"
NOTES_FILE="${2:-}"
[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "usage: scripts/release-wear.sh X.Y.Z [notes.md]"
[[ -z "$NOTES_FILE" || -f "$NOTES_FILE" ]] || die "notes file not found: $NOTES_FILE"
TAG="wear-v${VERSION}"
APK="build/ZenTask-Wear-${VERSION}.apk"

step "Preflight"
[[ -x "$APKSIGNER" ]] || die "apksigner not found (Android SDK build-tools)"
[[ "$(git branch --show-current)" == "$BRANCH" ]] || die "release from '$BRANCH'"
[[ -z "$(git status --porcelain)" ]] || die "working tree not clean"
git rev-parse -q --verify "refs/tags/$TAG" >/dev/null && die "tag $TAG already exists"
if [[ "$PUBLISH" == "1" && "$DRY_RUN" != "1" ]]; then
    gh auth status >/dev/null 2>&1 || die "gh is not logged in"
    git fetch -q origin "$BRANCH" --tags
    [[ "$(git rev-parse HEAD)" == "$(git rev-parse "origin/$BRANCH")" ]] \
        || die "$BRANCH is not in sync with origin/$BRANCH (pull or push first)"
fi
# In-app updates only install over a copy signed with the same key: the Mac's debug keystore (as for the phone app).
[[ -f "$HOME/.android/debug.keystore" ]] || die "~/.android/debug.keystore is missing (the watch app's release key)"

CURRENT="$(tr -d '[:space:]' < "$VERSION_FILE")"
newest="$(printf '%s\n%s\n' "$CURRENT" "$VERSION" | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)"
[[ "$VERSION" != "$CURRENT" && "$newest" == "$VERSION" ]] || die "$VERSION must be newer than $CURRENT"
echo "    Wear $CURRENT → $VERSION"

COMMITTED=0
undo() { if [[ "$DRY_RUN" == "1" || "$COMMITTED" == "0" ]]; then git checkout -q -- "$VERSION_FILE"; fi; }
trap undo EXIT

step "Bumping version"
echo "$VERSION" > "$VERSION_FILE"

if [[ "${SKIP_TESTS:-0}" != "1" ]]; then
    step "Running tests"
    ./gradlew -q :wear:testDebugUnitTest :shared:jvmTest || die "tests failed"
fi

step "Building the release APK"
./gradlew -q :wear:assembleRelease || die "Wear build failed"
mkdir -p build
cp apps/wear/build/outputs/apk/release/wear-release.apk "$APK"

step "Verifying the release"
"$APKSIGNER" verify "$APK" || die "APK signature does not verify"
want="$("$JAVA_HOME/bin/keytool" -list -v -keystore "$HOME/.android/debug.keystore" -storepass android -alias androiddebugkey 2>/dev/null \
    | sed -n 's/.*SHA256: *//p' | tr -d ':' | tr 'A-F' 'a-f' | awk 'NR==1')"
got="$("$APKSIGNER" verify --print-certs "$APK" | sed -n 's/.*certificate SHA-256 digest: *//p' | awk 'NR==1')"
[[ -n "$want" && "$got" == "$want" ]] || die "APK is not signed with the debug keystore (got $got)"
badging="$("$AAPT" dump badging "$APK" 2>/dev/null | awk 'NR==1')"
[[ "$badging" == *"name='$PACKAGE'"* ]] || die "unexpected package: $badging"
[[ "$badging" == *"versionName='$VERSION'"* ]] || die "APK version is not $VERSION: $badging"
echo "    $badging"
echo "    signed with the debug key, $APK sha256 $(shasum -a 256 "$APK" | awk '{print $1}')"

if [[ "$DRY_RUN" == "1" ]]; then
    step "Dry run — stopping before commit; version bump reverted. APK: $APK"
    exit 0
fi

step "Committing and tagging $TAG"
git add "$VERSION_FILE"
git commit -q -m "release(wear): $TAG"
COMMITTED=1
git tag -a "$TAG" -m "ZenTask Wear $VERSION"

if [[ "$PUBLISH" == "1" ]]; then
    step "Pushing and creating GitHub release $TAG"
    git push -q origin "$BRANCH" "$TAG"
    if [[ -n "$NOTES_FILE" ]]; then
        gh release create "$TAG" "$APK" -R "$REPO" --title "ZenTask Wear $VERSION" --notes-file "$NOTES_FILE" --latest=false
    else
        gh release create "$TAG" "$APK" -R "$REPO" --title "ZenTask Wear $VERSION" --generate-notes --latest=false
    fi
fi

if [[ "$PUBLISH" == "1" ]]; then clean_build_cache; rm -f build/ZenTask-Wear-*.apk; fi

step "Released ZenTask Wear $VERSION"
[[ "$PUBLISH" == "1" ]] && echo "    https://github.com/$REPO/releases/tag/$TAG"
exit 0
