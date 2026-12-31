#!/usr/bin/env bash
# Runs BookDuet's checks: `check.sh` for all of these, or `check.sh <part>...`.
# Parts: docs app-static app-lint app-test reader-page server-static server-test server-database client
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
  # Without test_reader.py, which needs a Mac and the model.
  (cd workers/bookduet-mac && python3 -m unittest test_turns test_voices test_install)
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
  # The tests for a phone run nowhere here, but must stay buildable.
  ./gradlew lintDebug :bookduet:app:compileDebugAndroidTestKotlin
}

part_app-test() {
  cd "$root/android"
  # The app's own modules are tested by the first task, the shared ones by the second.
  # verifyRoborazziDebug compares the pictures of our screens with the approved ones.
  # One module that fails doesn't hide what the others would say.
  ./gradlew testDebugUnitTest testAndroidHostTest verifyRoborazziDebug --continue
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

part_server-database() {
  pnpm --filter @bookorbit/types build
  pnpm --filter @bookorbit/plugin-api build
  # A database for this run only, on a free port. Its user is called what most will call it: Postgres looks for a table
  # in a schema with the user's name before all others.
  database=bookduet-check-$$
  docker run --detach --rm --name "$database" --publish 127.0.0.1::5432 \
    --env POSTGRES_USER=bookduet --env POSTGRES_PASSWORD=bookduet --env POSTGRES_DB=postgres \
    pgvector/pgvector:pg18-trixie > /dev/null
  trap 'docker rm --force "$database" > /dev/null' EXIT
  export E2E_DATABASE_URL="postgres://bookduet:bookduet@$(docker port "$database" 5432/tcp)/bookorbit_e2e"
  # One file at a time, as all share the database.
  export VITEST_MAX_WORKERS=1 JWT_SECRET=only-for-tests-only-for-tests-only-for-tests NODE_ENV=test
  pnpm --filter server e2e:db:prepare
  DATABASE_URL=$E2E_DATABASE_URL pnpm --filter server db:migrate
  pnpm --filter server exec vitest run --config vitest.config.e2e.ts test/bookduet
}

part_client() {
  pnpm --filter @bookorbit/types build
  pnpm --filter client lint:check
  pnpm --filter client format:check
  pnpm --filter client type-check
  # The tests expect American dates; the one left out checks a translation workflow this fork doesn't have.
  LC_ALL=en_US.UTF-8 pnpm --filter client test:unit --run --exclude scripts/sync-crowdin-translations.spec.mjs
}

all=(docs app-static app-lint app-test reader-page server-static server-test server-database client)
for part in "${@:-${all[@]}}"; do
  if ! declare -F "part_$part" > /dev/null; then
    echo "Unknown part: $part. Parts: ${all[*]}" >&2
    exit 2
  fi
  echo "== $part"
  ("part_$part")
done
