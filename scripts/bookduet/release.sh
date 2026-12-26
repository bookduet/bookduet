#!/usr/bin/env bash
# Publishes the app as a release on GitHub, where Obtainium finds it: `release.sh <notes.md>`. FORK.md says how.
# Without notes it builds and signs the app, and publishes nothing.
set -euo pipefail
notes=${1:+$(realpath -- "$1")}
cd "$(dirname "$0")/../.."

fail() { echo "error: $*" >&2; exit 1; }

repository=bookduet/bookduet
# Every release has this key: Android installs no update with another one.
certificate=2fd991eafda6c5ebf257a837c20257d902af84fb2518aec133cba77e5cc94b23
key=${BOOKDUET_KEY:-$HOME/.config/bookduet}
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' android/local.properties)}
tools=$(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)
version=$(sed -n 's/.*versionName = "\(.*\)"/\1/p' android/bookduet/app/build.gradle.kts)
commit=$(git rev-parse HEAD)

if [ -n "$notes" ]; then
  [ -s "$notes" ] || fail "no notes in $notes"
  [ -z "$(git status --porcelain)" ] || fail "commit or stash your changes first"
  [ "$(git ls-remote origin refs/heads/main | cut -f1)" = "$commit" ] || fail "this isn't main as it is on GitHub"
  [ -z "$(git ls-remote origin "refs/tags/v$version")" ] || fail "v$version is out already: raise versionName"
  checks=$(gh run list --repo "$repository" --workflow Checks --branch main --commit "$commit" --limit 1 --json conclusion --jq '.[].conclusion')
  [ "$checks" = success ] || fail "the checks of this commit have not passed on GitHub"
fi

(cd android && ./gradlew --quiet :bookduet:app:assembleRelease)
built=android/bookduet/app/build/outputs/apk/release
app=$built/bookduet-$version.apk
"$tools/zipalign" -P 16 -f 4 "$built/app-release-unsigned.apk" "$app"
"$tools/apksigner" sign --ks "$key/release.jks" --ks-pass "file:$key/release.password" "$app"
"$tools/apksigner" verify --print-certs "$app" | grep -q "SHA-256 digest: $certificate" || fail "signed with another key"
echo "$PWD/$app"

if [ -n "$notes" ]; then
  [ -z "$(git status --porcelain)" ] && [ "$(git rev-parse HEAD)" = "$commit" ] || fail "the code changed during the build"
  gh release create "v$version" "$app" --repo "$repository" --target "$commit" --title "BookDuet $version" --notes-file "$notes"
fi
