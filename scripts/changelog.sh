#!/usr/bin/env bash
# Prints the release notes of the version in app/build.gradle, or fails if one language lacks them.
set -euo pipefail
cd "$(dirname "$0")/.."
version=$(sed -nE "s/^ *versionName '([0-9]+(\.[0-9]+){1,3})'$/\1/p" app/build.gradle)
[ -n "$version" ] || { echo "No plain versionName in app/build.gradle" >&2; exit 1; }
if [ "${1:-}" = --version ]; then echo "$version"; exit; fi

section() {
    awk -v heading="## $version" '$0 == heading { on = 1; next } /^## / { on = 0 } on' "$1"
}

for entry in 'CHANGELOG.md|English' 'CHANGELOG.de.md|Deutsch' 'CHANGELOG.ru.md|Русский'; do
    text=$(section "${entry%%|*}")
    grep -q '^- ' <<< "$text" || { echo "${entry%%|*} has nothing about $version" >&2; exit 1; }
    printf '## %s\n%s\n\n' "${entry##*|}" "$text"
done
