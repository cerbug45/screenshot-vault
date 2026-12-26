#!/usr/bin/env bash
# Temporary, test/ci-main only: commits a test summary to ci-logs/ so it can be read with git. Remove before merging.
name="$1"
{
  echo "commit $GITHUB_SHA"
  python3 - <<'PY'
import glob, xml.etree.ElementTree as ET
total = failed = skipped = 0
bad = []
for f in glob.glob('app/build/test-results/**/*.xml', recursive=True) + glob.glob('app/build/outputs/androidTest-results/**/*.xml', recursive=True):
    for case in ET.parse(f).getroot().iter('testcase'):
        total += 1
        skipped += case.find('skipped') is not None
        for x in case.findall('failure') + case.findall('error'):
            failed += 1
            bad.append(f"FAIL {case.get('classname')}.{case.get('name')}: {(x.get('message') or x.text or '')[:300]}")
print(f"tests={total} failed={failed} skipped={skipped}")
print('\n'.join(bad))
PY
  [ -f smoke.log ] && { echo "===== smoke ====="; tail -150 smoke.log; }
  ls app/build/reports/lint-results-debug.txt >/dev/null 2>&1 && { echo "===== lint ====="; tail -60 app/build/reports/lint-results-debug.txt; }
} > "/tmp/$name.txt"
for _ in 1 2 3 4 5 6; do
  git fetch -q origin test/ci-main && git checkout -qf FETCH_HEAD || exit 1
  mkdir -p ci-logs && cp "/tmp/$name.txt" ci-logs/ && git add -f "ci-logs/$name.txt"
  git -c user.name=ci -c user.email=ci@localhost commit -qm "ci log: $name [skip ci]" || exit 0
  git push -q origin HEAD:test/ci-main && exit 0
  sleep $((RANDOM % 15 + 3))
done
exit 1
