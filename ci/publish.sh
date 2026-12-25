#!/bin/bash
# Temporary: push ./out to an orphan branch diag/<name> so results can be read back.
set -e
d=$(mktemp -d); cp -r out/. "$d"; cd "$d"
git init -q; git checkout -q -b "diag/$1"
git add -A; git -c user.name=ci -c user.email=ci@invalid commit -qm "diag $1 $GITHUB_SHA"
git push -qf "https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git" "diag/$1"
