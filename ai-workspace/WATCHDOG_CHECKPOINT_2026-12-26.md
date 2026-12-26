# Watchdog checkpoint — 2026-12-26

## Scope and safety

- Repository: `ilya174/mobilebot11`
- Base branch: `main`
- Base commit inspected: `ced1347e8a290db45675c9dfa33b34dd1d7dc7cf` (2026-12-24)
- Working branch: `docs/watchdog-checkpoint-2026-12-26`
- This checkpoint is documentation-only. No source, workflow, tests, secrets, APKs, or repository settings were changed.
- No existing PR files were edited. No merge or main-branch write was performed.

## Queue and open work

The queue is not idle: PR #37 was opened on 2026-12-25 and adds a recovery path that reuses a saved readable artifact and resumes independent verification. It is stacked on PR #36. PR #36 is stacked on #35.

Open PRs observed on 2026-12-26:

- #37 — resume verification from saved task artifacts.
- #36 — inventory recovery and Russian request parsing.
- #35 — preserve inventory template interpolation.
- #34 — Android GitHub write-target guard.
- #33 — MCP GitHub write-target guard.
- #29 — validation workflow without APK builds.
- #28 — audit decisions and continuous-loop documentation.
- #2 — read-only MCP connector.

PR #37's head commit `1ddbeb24859c1caec3af82f352c96b9779ae3c5c` had zero GitHub check-runs at inspection time. Its description says Gradle tests were not run. Do not treat the patch as verified.

## Worker distinction

There are two different mechanisms:

1. **Per-task Android worker exists on main.** `TaskWorkScheduler.enqueue` creates a unique WorkManager request using `ExistingWorkPolicy.KEEP`. `MainActivity.addTask` routes supported artifact tasks to `enqueueArtifactTask`, which invokes the scheduler. This is event-driven execution for an individual user task, not a perpetual autonomous development coordinator.
2. **Continuous project-level event-driven coordinator is not evidenced as deployed.** The continuous-loop specification in PR #28 describes the desired recover/select/execute/verify/publish/persist/continue dispatcher and explicitly says it is not implemented. No deployed dispatcher, durable development queue lease, or worker-completion event chaining was verified in this run.

The daily watchdog is only a backup audit. It must not be described as the primary worker or as proof of automatic continuation.

## CI and release gate

The latest workflow run listed on main was Project validation run `51627373358`, created 2026-12-24, conclusion `failure`, head `ced1347e8a290db45675c9dfa33b34dd1d7dc7cf`.

The current main workflow `.github/workflows/android.yml` runs unit tests and then explicitly runs `assembleDebug`, builds a generated starter APK, and uploads an APK artifact. PR #29 proposes removing APK build/upload from ordinary validation but remains open. Do not trigger this workflow while APK build prohibition applies. A green result on an older PR workflow is not evidence that the current main workflow is safe.

## Decisions for next cycle

1. Keep #35 → #36 → #37 as a stacked chain; do not edit their files in parallel.
2. Resolve the no-APK CI workflow through review of existing PR #29; do not create a competing workflow change.
3. Once safe validation is available, run the permitted unit/static checks on the worker recovery changes and inspect retry/idempotency behavior.
4. Separately implement and test the project-level event dispatcher: durable queue, lease/lock, idempotency key, completion event, bounded cycle, checkpoint, and continuation trigger.
5. Keep the daily watchdog as recovery-only. Do not create another schedule or duplicate automation.
6. Never build/publish APK, expose secrets, weaken tests, modify main, or merge PRs.

## Verification limits

- GitHub metadata, open PR list, changed-file lists, current main source, relevant documentation, and latest workflow runs were inspected.
- No Gradle or Android-device tests were run in this watchdog package.
- No PR head was modified and no CI workflow was triggered.
