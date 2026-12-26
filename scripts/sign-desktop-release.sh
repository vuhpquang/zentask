#!/usr/bin/env bash
# scripts/sign-desktop-release.sh — sign a desktop release's checksums on the owner's Mac.
#
#   scripts/sign-desktop-release.sh desktop-v0.1.0 <run-id>
#
# The checksums are computed HERE from the artifacts of the exact build run that produced the release (not from the
# SHA256SUMS file already on the release, which anyone with write access could have replaced). Only the two expected
# files may be there. The signature is made with the release key (~/.config/zentask-desktop-signing/release.pem, never
# in CI) and checked with its public key. Then the release gets SHA256SUMS + SHA256SUMS.sig, and the bundles on the
# release are downloaded again and compared with these checksums. Any difference stops the script.
source "$(dirname "$0")/lib/env.sh"

REPO="vuhpquang/zentask"
TAG="${1:-}"
RUN_ID="${2:-}"
[[ "$TAG" =~ ^desktop-v([0-9]+\.[0-9]+\.[0-9]+)$ ]] || die "usage: scripts/sign-desktop-release.sh desktop-vX.Y.Z <run-id>"
VERSION="${BASH_REMATCH[1]}"
[[ "$RUN_ID" =~ ^[0-9]+$ ]] || die "usage: scripts/sign-desktop-release.sh desktop-vX.Y.Z <run-id>"

OPENSSL="${OPENSSL:-/opt/homebrew/bin/openssl}"
KEY="${ZENTASK_DESKTOP_KEY:-$HOME/.config/zentask-desktop-signing/release.pem}"
[[ -x "$OPENSSL" ]] || die "Homebrew openssl (Ed25519) not found at $OPENSSL (set OPENSSL=)"
[[ -f "$KEY" ]] || die "release key not found: $KEY"

step "Checking that run $RUN_ID is the build of $TAG"
# Provenance: the run must be this repo's desktop workflow, started by hand on main, and built the commit the tag points
# to on origin (the workflow checks out the tag by name, so the tag itself must still be where we tagged it).
git fetch -q origin --tags
TAG_COMMIT="$(git rev-parse -q --verify "refs/tags/$TAG^{commit}")" || die "tag $TAG is not here"
REMOTE_COMMIT="$(git ls-remote origin "refs/tags/$TAG^{}" | awk '{print $1}')"
[[ -n "$REMOTE_COMMIT" && "$REMOTE_COMMIT" == "$TAG_COMMIT" ]] || die "origin's $TAG is not the commit we tagged"
RUN="$(gh api "repos/$REPO/actions/runs/$RUN_ID" -q '[.path, .event, .head_branch, .head_sha, .conclusion] | join(" ")')"
read -r RUN_PATH RUN_EVENT RUN_BRANCH RUN_SHA RUN_CONCLUSION <<< "$RUN"
[[ "$RUN_PATH" == ".github/workflows/desktop-build.yml" ]] || die "run $RUN_ID is not the desktop build workflow"
[[ "$RUN_EVENT" == "workflow_dispatch" && "$RUN_BRANCH" == "main" ]] || die "run $RUN_ID was not started by hand on main"
[[ "$RUN_SHA" == "$TAG_COMMIT" ]] || die "run $RUN_ID was built from $RUN_SHA, the tag is $TAG_COMMIT"
[[ "$RUN_CONCLUSION" == "success" ]] || die "run $RUN_ID is '$RUN_CONCLUSION', not success"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/run" "$WORK/out" "$WORK/release"

step "Computing the checksums from that run's artifacts"
gh run download "$RUN_ID" -R "$REPO" -D "$WORK/run"
NAMES=("ZenTask-${VERSION}-windows.msi" "ZenTask-${VERSION}-linux.deb")
for name in "${NAMES[@]}"; do
    found="$(find "$WORK/run" -type f -name "$name")"
    [[ "$(printf '%s\n' "$found" | grep -c .)" == "1" ]] || die "expected exactly one $name in the run's artifacts"
    cp "$found" "$WORK/out/$name"
done
(cd "$WORK/out" && sha256sum "${NAMES[@]}" > SHA256SUMS)
cat "$WORK/out/SHA256SUMS"

step "Signing SHA256SUMS with the release key"
"$OPENSSL" pkeyutl -sign -inkey "$KEY" -rawin -in "$WORK/out/SHA256SUMS" -out "$WORK/out/SHA256SUMS.sig"
"$OPENSSL" pkey -in "$KEY" -pubout -out "$WORK/pub.pem"
"$OPENSSL" pkeyutl -verify -pubin -inkey "$WORK/pub.pem" -rawin -in "$WORK/out/SHA256SUMS" -sigfile "$WORK/out/SHA256SUMS.sig" >/dev/null \
    || die "the new signature does not verify with the public key"

step "Attaching the files and the signature to $TAG"
gh release upload "$TAG" "$WORK/out/${NAMES[0]}" "$WORK/out/${NAMES[1]}" "$WORK/out/SHA256SUMS" "$WORK/out/SHA256SUMS.sig" -R "$REPO" --clobber

step "Downloading the release again and comparing with the signed checksums"
gh release download "$TAG" -R "$REPO" -p 'ZenTask-*' -p SHA256SUMS -p SHA256SUMS.sig -D "$WORK/release" --clobber
(cd "$WORK/release" && sha256sum -c --quiet SHA256SUMS) || die "the release files do not match the signed checksums"
"$OPENSSL" pkeyutl -verify -pubin -inkey "$WORK/pub.pem" -rawin -in "$WORK/release/SHA256SUMS" -sigfile "$WORK/release/SHA256SUMS.sig" >/dev/null \
    || die "the signature on the release does not verify"
echo "    Signed and verified: https://github.com/$REPO/releases/tag/$TAG"
