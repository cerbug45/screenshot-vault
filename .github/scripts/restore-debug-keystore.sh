#!/usr/bin/env bash
# Puts the debug keystore kept in the DEBUG_KEYSTORE_BASE64 secret where Gradle looks for it, so that every build is
# signed with the same key. The repository is public: the keystore must never be committed or printed.
set -euo pipefail
if [ -z "${DEBUG_KEYSTORE_BASE64:-}" ]; then
  echo "::warning::DEBUG_KEYSTORE_BASE64 is not set; this build is signed with a new key and its fingerprints differ"
  exit 0
fi
directory="${ANDROID_USER_HOME:-$HOME/.android}"
mkdir -p "$directory"
printf '%s' "$DEBUG_KEYSTORE_BASE64" | tr -d '[:space:]' | base64 -d > "$directory/debug.keystore"
# Fails here, not at the end of a long build, if the secret was not pasted whole.
keytool -list -keystore "$directory/debug.keystore" -storepass android -alias androiddebugkey > /dev/null
echo "The debug keystore is in place."
