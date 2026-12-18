# Living Project Context

Keep this file under ~100 lines. Read before starting work; update when architecture, active focus, or decisions change; prune closed-spec clutter.

## Active Focus

- Parent spec: none
- Active tickets: none
- Current milestone / goal: Bong Skills setup complete; ready for initial project plan

## Architecture Snapshot

- Repository: https://github.com/soubarnak/blue-j-android (Android Java project)
- Local reference clone (gitignored): BlueJ-Greenfoot/ (upstream BlueJ 6.0.1 / Greenfoot 4.0.0 source)

## Decision Log (ADRs)

<!-- Format: - YYYY-MM-DD: <Decision>. Reason: <why>. Rejected: <alternative>. -->

## Known Gotchas

- ECJ Java 17 bootclasspath stubs on Android & Linux JDKs (`StringConcatFactory` missing from `android.jar`; `jmods/` absent on Void Linux): docs/learnings/ecj-android-bootclasspath-stubs.md.

<!-- One line per active gotcha, linking its lesson file: - <gotcha>: docs/learnings/<slug>.md. The detail (root cause, evidence, fix, prevention) lives in docs/learnings/, not here; link only the lessons that matter now. -->
