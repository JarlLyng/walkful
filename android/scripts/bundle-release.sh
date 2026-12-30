#!/bin/bash
# Builds a signed bundle for Google Play, as WODrounds and It's chopped do. It uploads nothing.
#
#   android/scripts/bundle-release.sh internal     a bundle that is only for testing
#   android/scripts/bundle-release.sh production   the bundle meant for the store
#
# The word is the environment Sentry files its crash reports under. A bundle keeps it when it's
# promoted from a test track, so build the one meant for the store with "production" from the start.
#
# The upload key is ~/.android/keystores/walkful-upload.jks (alias "upload"), outside the repo, and its
# password is in the macOS keychain under the service "walkful-android-upload". The password is never
# printed or written to a file. The Sentry DSN comes from SENTRY_DSN in the environment or sentry.dsn in
# android/local.properties, and Gradle stops a signed build without one (app/build.gradle.kts).
#
# R8 renames the code, so a stack trace needs this bundle's mapping to be read. Google Play gets it inside
# the bundle. For Sentry the bundle gets an ID of its own, and the mapping is kept under that ID in
# ~/.android/mappings/walkful/ (docs/SENTRY.md, "Android").
#
# Raise versionCode in app/build.gradle.kts before each upload: Play takes every number once.
set -euo pipefail

environment="${1:-}"
case "$#:$environment" in
    1:internal | 1:production) ;;
    *) echo "Usage: $0 internal|production" >&2; exit 2 ;;
esac

cd "$(dirname "$0")/.."
store="$HOME/.android/keystores/walkful-upload.jks"
service="walkful-android-upload"
bundle="app/build/outputs/bundle/release/app-release.aab"
mapping="app/build/outputs/mapping/release/mapping.txt"
kept="$HOME/.android/mappings/walkful"

[ -f "$store" ] || { echo "No upload key at $store." >&2; exit 1; }

# A Mac with only Homebrew's Java has no system Java, and Gradle needs one.
homebrew="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
if [ -z "${JAVA_HOME:-}" ] && [ -d "$homebrew" ]; then export JAVA_HOME="$homebrew"; fi
[ -x "${JAVA_HOME:-}/bin/jarsigner" ] || { echo "No JDK: set JAVA_HOME to a JDK 17." >&2; exit 1; }

password="$(security find-generic-password -s "$service" -w 2>/dev/null)" && [ -n "$password" ] || {
    echo "No password in the keychain under \"$service\"." >&2; exit 1; }

uuid="$(uuidgen | tr '[:upper:]' '[:lower:]')"

# No daemon, so the password isn't kept in a Gradle that runs on.
WALKFUL_UPLOAD_STORE="$store" WALKFUL_UPLOAD_PASSWORD="$password" WALKFUL_SENTRY_ENVIRONMENT="$environment" \
    ./gradlew --no-daemon --console=plain -q :app:bundleRelease -PsentryProguardUuid="$uuid"

# Without a key Gradle builds an unsigned bundle and says nothing.
signed="$("$JAVA_HOME/bin/jarsigner" -verify "$bundle")"
case "$signed" in
    *"jar verified."*) ;;
    *) echo "The bundle isn't signed: $PWD/$bundle" >&2; exit 1 ;;
esac

code="$(sed -nE 's/^ *versionCode = ([0-9]+).*/\1/p' app/build.gradle.kts)"
name="$(sed -nE 's/^ *versionName = "([^"]+)".*/\1/p' app/build.gradle.kts)"
[ -f "$mapping" ] || { echo "No R8 mapping at $PWD/$mapping." >&2; exit 1; }
mkdir -p "$kept"
cp "$mapping" "$kept/$code-$uuid-mapping.txt"

# "-dirty" after the commit means it holds changes that aren't committed. The tags are iOS's versions.
echo "Walkful $name ($code) for Android, $environment, from $(git describe --always --dirty --exclude '*')" >&2
echo "Mapping: $kept/$code-$uuid-mapping.txt" >&2
echo "$PWD/$bundle"
