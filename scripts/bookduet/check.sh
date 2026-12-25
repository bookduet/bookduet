#!/usr/bin/env bash
# Runs BookDuet's checks: `check.sh` for all of these, or `check.sh <part>...`.
# Parts: docs app-static app-lint app-test reader-page server-static server-test client
set -euo pipefail
cd "$(dirname "$0")/../.."
root=$PWD

# A few of BookOrbit's tests time out when every core runs tests.
export VITEST_MAX_WORKERS=${VITEST_MAX_WORKERS:-$(( ($(nproc) + 1) / 2 ))}

part_docs() {
  # An update from BookOrbit can bring back workflows that publish; none but ours may run here.
  if git ls-files .github/workflows | grep -v '/bookduet-'; then
    echo "error: not our workflows; remove them (see FORK.md)." >&2
    return 1
  fi
  export PYTHONDONTWRITEBYTECODE=1
  python3 scripts/bookduet/check_docs.py
  python3 scripts/bookduet/check_structure.py
  python3 -m unittest discover -s scripts/bookduet -p 'test_*.py'
  python3 docs/bookduet/screens/build.py --check
}

part_app-static() {
  cd "$root/android"
  scripts/check-hardcoded-text.sh
  scripts/check-single-http-client.sh
  scripts/check-kmp-readiness.sh
  ./gradlew detekt
}

part_app-lint() {
  cd "$root/android"
  ./gradlew lintDebug
}

part_app-test() {
  cd "$root/android"
  # The app's own modules are tested by the first task, the shared ones by the second.
  # verifyRoborazziDebug compares the pictures of our screens with the approved ones.
  ./gradlew testDebugUnitTest testAndroidHostTest verifyRoborazziDebug
}

part_reader-page() {
  cd "$root/android/reader-tests"
  npm ci
  npx playwright test
}

part_server-static() {
  pnpm --filter @bookorbit/types build
  pnpm --filter server lint:check
  pnpm --filter server format:check
  pnpm --filter server type-check
  pnpm --filter @bookorbit/read-aloud-worker type-check
}

part_server-test() {
  pnpm --filter @bookorbit/types build
  # Written by a local server build; it would count as code without tests.
  rm -f server/src/metadata.ts
  pnpm --filter server test:cov
  pnpm --filter @bookorbit/read-aloud-worker test
}

part_client() {
  pnpm --filter @bookorbit/types build
  pnpm --filter client lint:check
  pnpm --filter client format:check
  pnpm --filter client type-check
  # The tests expect American dates; the one left out checks a translation workflow this fork doesn't have.
  LC_ALL=en_US.UTF-8 pnpm --filter client test:unit --run --exclude scripts/sync-crowdin-translations.spec.mjs
}

all=(docs app-static app-lint app-test reader-page server-static server-test client)
for part in "${@:-${all[@]}}"; do
  if ! declare -F "part_$part" > /dev/null; then
    echo "Unknown part: $part. Parts: ${all[*]}" >&2
    exit 2
  fi
  echo "== $part"
  ("part_$part")
done
