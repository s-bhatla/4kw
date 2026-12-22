#!/usr/bin/env bash
# Builds, tags and publishes a GitHub Release of 4kw with the signed APK attached.
#
# Usage (from the repo root): scripts/release.sh [notes-file]
#   notes-file  Markdown release notes. Omitted: GitHub generates notes from the commits.
#
# Bump versionName and versionCode in app/build.gradle.kts and commit before running.
set -euo pipefail

die() { echo "release: $*" >&2; exit 1; }
step() { echo; echo "==> $*"; }

gradle_file=app/build.gradle.kts
[[ -f $gradle_file ]] || die "run this from the repo root."

notes=${1:-}
[[ -z $notes || -f $notes ]] || die "notes file '$notes' not found."

version=$(sed -nE 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)".*/\1/p' "$gradle_file" | head -n1)
code=$(sed -nE 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+).*/\1/p' "$gradle_file" | head -n1)
[[ -n $version ]] || die "no versionName in $gradle_file."
[[ -n $code ]] || die "no versionCode in $gradle_file."
tag="v$version"
apk="build/release/4kw-$version.apk"
echo "Releasing 4kw $version (versionCode $code) as $tag"

step "Checking the working tree"
[[ -z $(git status --porcelain) ]] || die "the working tree has uncommitted changes. Commit or stash them first."

step "Checking that $tag is new"
git rev-parse -q --verify "refs/tags/$tag" >/dev/null && die "tag $tag already exists locally. Bump versionName."
[[ -z $(git ls-remote --tags origin "refs/tags/$tag") ]] || die "tag $tag already exists on origin. Bump versionName."

# Android refuses to install a lower versionCode over a higher one.
previous=$(git tag --list 'v*' --sort=-v:refname | head -n1)
if [[ -n $previous ]]; then
    previous_code=$(git show "$previous:$gradle_file" | sed -nE 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+).*/\1/p' | head -n1)
    if [[ -n $previous_code ]] && (( code <= previous_code )); then
        die "versionCode $code is not above $previous_code from $previous. Bump versionCode."
    fi
fi

step "Checking the GitHub CLI"
command -v gh >/dev/null || die "gh is not installed. Get it from https://cli.github.com."
gh auth status >/dev/null 2>&1 || die "gh is not signed in. Run 'gh auth login'."

if [[ ${OSTYPE:-} == msys* || ${OSTYPE:-} == cygwin* ]]; then gradlew=./gradlew.bat; else gradlew=./gradlew; fi
step "Running unit tests and building the release APK ($gradlew)"
"$gradlew" testDebugUnitTest assembleRelease

step "Copying the APK to $apk"
mkdir -p build/release
cp app/build/outputs/apk/release/app-release.apk "$apk"

step "Tagging $tag"
git tag -a "$tag" -m "4kw $version"

step "Pushing $tag to origin"
git push origin "$tag"

step "Publishing the GitHub release"
if [[ -n $notes ]]; then
    gh release create "$tag" "$apk" --title "4kw $version" --notes-file "$notes"
else
    gh release create "$tag" "$apk" --title "4kw $version" --generate-notes
fi

echo
echo "Released 4kw $version: $(gh release view "$tag" --json url --jq .url)"
