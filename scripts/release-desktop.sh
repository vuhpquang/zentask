#!/usr/bin/env bash
# scripts/release-desktop.sh — release the ZenTask Windows and Linux app (its own version line, apps/desktop/VERSION).
#
#   scripts/release-desktop.sh 0.1.0 notes.md    # notes: user-facing Markdown, shown on the release page
#   PUBLISH=0 scripts/release-desktop.sh 0.1.0   # commit + tag locally, no push / release (office)
#   SKIP_TESTS=1 ...                             # skip the desktop and shared JVM tests
#
# Steps: preflight → bump apps/desktop/VERSION → tests → commit + tag desktop-vX.Y.Z → push main + tag → GitHub
# release (NOT marked Latest, so the Mac and phone updaters, which read /releases/latest, never pick it) → start the
# "Desktop build (Windows, Linux)" workflow on the tag, which builds the .msi and .deb, writes SHA256SUMS and attaches
# them to the release. The app's in-app updater reads the newest desktop-v* release and checks the SHA256SUMS.
source "$(dirname "$0")/lib/env.sh"

REPO="vuhpquang/zentask"
BRANCH="main"
VERSION_FILE="apps/desktop/VERSION"
PUBLISH="${PUBLISH:-1}"

VERSION="${1:-}"
NOTES_FILE="${2:-}"
[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "usage: scripts/release-desktop.sh X.Y.Z [notes.md]"
[[ "$PUBLISH" == "0" || -f "$NOTES_FILE" ]] || die "notes file needed to publish: ${NOTES_FILE:-<missing>}"
TAG="desktop-v${VERSION}"

step "Preflight"
[[ "$(git branch --show-current)" == "$BRANCH" ]] || die "release from '$BRANCH'"
[[ -z "$(git status --porcelain)" ]] || die "working tree not clean"
git rev-parse -q --verify "refs/tags/$TAG" >/dev/null && die "tag $TAG already exists"
if [[ "$PUBLISH" != "0" ]]; then
    gh auth status >/dev/null 2>&1 || die "gh is not logged in"
    git fetch -q origin "$BRANCH" --tags
    git rev-parse -q --verify "refs/tags/$TAG" >/dev/null && die "tag $TAG already exists on origin"
    [[ "$(git rev-parse HEAD)" == "$(git rev-parse "origin/$BRANCH")" ]] || die "$BRANCH is not in sync with origin/$BRANCH"
fi

CURRENT="$(tr -d '[:space:]' < "$VERSION_FILE")"
newest="$(printf '%s\n%s\n' "$CURRENT" "$VERSION" | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)"
[[ "$VERSION" != "$CURRENT" && "$newest" == "$VERSION" ]] || die "$VERSION must be newer than $CURRENT"
echo "    Desktop $CURRENT → $VERSION"

step "Bumping version"
echo "$VERSION" > "$VERSION_FILE"

if [[ "${SKIP_TESTS:-0}" != "1" ]]; then
    step "Running tests"
    ./gradlew -q :desktop:test :shared:jvmTest || { git checkout -q -- "$VERSION_FILE"; die "tests failed"; }
fi

step "Committing and tagging $TAG"
git add "$VERSION_FILE"
git commit -q -m "release(desktop): $TAG

Co-Authored-By: Claude Haiku 5.5 <noreply@anthropic.com>"
git tag -a "$TAG" -m "ZenTask desktop $VERSION"

if [[ "$PUBLISH" == "0" ]]; then
    step "Local only (PUBLISH=0): commit and tag $TAG are not pushed, no release yet."
    exit 0
fi

step "Pushing and creating the GitHub release $TAG (not Latest)"
git push -q origin "$BRANCH" "$TAG"
gh release create "$TAG" -R "$REPO" --title "ZenTask desktop $VERSION" --notes-file "$NOTES_FILE" --latest=false
echo "    https://github.com/$REPO/releases/tag/$TAG"

step "Building the Windows and Linux files and attaching them to $TAG"
gh workflow run desktop-build.yml -R "$REPO" -f release_tag="$TAG"
sleep 10
# The run of this commit, started by hand on main (not just the newest run of any branch).
TAG_SHA="$(git rev-parse "$TAG^{commit}")"
RUN_ID="$(gh run list -R "$REPO" --workflow desktop-build.yml --branch main --event workflow_dispatch --limit 10 \
    --json databaseId,headSha -q ".[] | select(.headSha == \"$TAG_SHA\") | .databaseId" | head -n 1)"
[[ -n "$RUN_ID" ]] || die "couldn't find the build run; sign SHA256SUMS by hand once it has attached it"
gh run watch "$RUN_ID" -R "$REPO" --exit-status || die "the build run failed (gh run view $RUN_ID -R $REPO --log-failed)"

# The checksums are computed and signed on the owner's Mac from this run's artifacts (scripts/sign-desktop-release.sh):
# the private key never goes to CI, and the app refuses any checksum file without the signature.
step "Signing the release checksums on this Mac"
"$(dirname "$0")/sign-desktop-release.sh" "$TAG" "$RUN_ID" || die "signing failed; the release has no signature yet: run scripts/sign-desktop-release.sh $TAG $RUN_ID"

clean_build_cache
