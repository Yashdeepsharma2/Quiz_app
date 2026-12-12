#!/usr/bin/env bash
# Run only on a trusted, backed-up workstation for a NEW upload identity.
set -eu
umask 077
cd "$(dirname "$0")/.."
if [[ -e quizx-release.jks || -L quizx-release.jks ]]; then
    echo 'Existing quizx-release.jks found. Refusing to overwrite it.' >&2
    exit 1
fi
if [[ ! -t 0 ]]; then
    echo 'Run interactively on your own machine. Never send passwords in chat.' >&2
    exit 1
fi
read -r -p 'Use only for a new upload key. Type NEW to continue: ' confirm
[[ "$confirm" == NEW ]] || exit 1
keytool -genkeypair -storetype JKS -keystore quizx-release.jks -alias quizx \
    -keyalg RSA -keysize 2048 -validity 10000
printf '%s\n' 'Back up quizx-release.jks and the passwords securely. Set KEY_ALIAS=quizx and both passwords in local.properties.'
