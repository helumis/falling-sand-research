# Documentation Audit

Initial audit date: 2026-12-07; release update: 2026-12-08. The repository was checked against source, Gradle module files, test output, CLI/parser code, and current Git state. The working tree was already dirty before this audit; uncommitted content is not represented by the baseline commit date below.

## Repository Snapshot

- Branch: `main`
- HEAD: `8624708a6cab73c5ceb1b8001aa6d3631ba48280` (`feat(benchmark): complete pilot preflight infrastructure`)
- Worktree: dirty, with modified implementation/docs and untracked Visualizer/diagnostic files.
- Gradle: 9.9.3; Java: 25.0.2, Oracle Corporation HotSpot, macOS 27.0.1 ARM64.
- Latest forced test run: 95 cases, 94 passed, 1 opt-in test skipped, 0 failed. `./gradlew build --no-daemon` succeeded. The release-specific results are recorded in [MVP Release Report](MVP_RELEASE_REPORT.md).
- `experiments/configs/` contains only `.gitkeep`. `experiments/results/` contains a new, non-formal exploratory experiment `mvp-closure-smoke-20261208` plus `.gitkeep`; it is not a formal Pilot schedule or matrix.
- `README.html` is not present in the worktree; `.gitignore` retains an ignore rule for that generated path, so it is not an authoritative documentation source.

## Inventory and Classification

Latest committed update is reported where Git history is available. The working-tree edits shown in this audit are newer and remain uncommitted.

Status labels: `CURRENT` means supported by the implementation checked here; `INCOMPLETE` means still useful but missing required operational detail; `OUTDATED` means at least one current description was wrong and has been corrected; `HISTORICAL` means retained as a past-stage record rather than a current manual; `DUPLICATED` means content should be represented by one owner and linked elsewhere.

| Path | Purpose | Last update information | Status | Difference from implementation / recommended handling |
| --- | --- | --- | --- | --- |
| `README.md` | Project overview, modules, build/run quick start | Last committed 2026-12-07 (`8624708`); modified in worktree | INCOMPLETE | Quick start is useful. It now links to the docs index rather than duplicating each document description. The Temurin wording is a recommended runtime, not the runtime measured in this audit; the Oracle JDK is recorded in validation/provenance reports. |
| `docs/ARCHITECTURE.md` | Module graph, Core structure, tick flow, chunk queues, benchmark architecture | Last committed 2026-12-07 (`8624708`); modified in worktree | OUTDATED, updated | Original graph omitted Visualizer's direct Benchmark dependency. Diagnostic snapshot arrays are copied but caller-mutable; diagnostic callbacks are inside strategy timing when enabled. Both descriptions have been corrected. |
| `docs/BENCHMARKING.md` | Benchmark CLI, factors, timing, metrics, Git gate, Pilot workflow | Last committed 2026-12-07 (`8624708`); modified in worktree | INCOMPLETE | Phase 6.1 formal defaults are documented. Pilot CLI planning currently hardcodes those defaults and cannot express the requested Tiny Pilot matrix; add an explicit, tested planning interface before using this CLI for Tiny Pilot. |
| `docs/CSV_SCHEMA_V2.md` | Exact Run/Tick CSV headers and lifecycle rules | Last committed 2026-12-07 (`8624708`); modified in worktree | CURRENT | Header constants in `BenchmarkResultWriter` match the documented V2 fields. Pilot schedule has separate Snapshot/environment provenance columns. Keep this as the field-definition owner; do not duplicate it in reports. |
| `docs/SIMULATION_SEMANTICS.md` | Normative Core behavior and metric interpretation | Last committed 2026-12-07 (`8624708`); modified in worktree | OUTDATED, updated | The diagnostics section incorrectly described callback collection as outside Tick timing. It now distinguishes callback cost inside `UpdateStrategy.step()` from post-step snapshot copying and standard Benchmark diagnostics-off behavior. |
| `docs/VISUALIZER.md` | Visualizer operation and control manual | No committed history; untracked in current worktree | OUTDATED, updated | The speed shortcuts overlapped with brush-radius shortcuts in code. The code now reserves `[`/`]` for brush radius and `-`/`=` for speed. The manual now states clock, resize, focus-loss, synchronous archive I/O, and measured-TPS limitations. Interactive smoke is still unverified in this audit. |
| `docs/README.md` | Documentation index and ownership map | Added during this audit | CURRENT | New single navigation entry. It links to existing specifications and explicitly states that Phase 8 results do not exist yet. |
| `docs/DOCUMENTATION_AUDIT.md` | This document inventory and consistency report | Added during this audit | CURRENT | Distinguishes current, outdated, incomplete, historical, and duplicated content without rewriting historical reports. |
| `docs/PHASE_7_8_AUDIT.md` | Source-level Phase 7.8 findings | Added during this audit | CURRENT | Records implementation facts, fixes, and unverified native/long-session behavior. |
| `docs/PHASE_7_8_VALIDATION.md` | Phase 7.8 exit criteria and evidence | Added during this audit | CURRENT | Separates completed checks from remaining manual/runtime gates; Phase 7.8 is not declared complete. |
| `docs/MVP_RELEASE_REPORT.md` | Release handoff, evidence, limitations, and decision | Added during Phase 8 closure on 2026-12-08 | CURRENT | Records fresh build/test results and the small exploratory reproducibility check; visible F5 GUI, focus-loss, and 10-minute acceptance remain untested. |
| `experiments/analysis/phase7-8-diagnostics-overhead.csv` | Opt-in diagnostics overhead observations | Generated during this audit | CURRENT, NON-FORMAL | 36 paired raw observations under one test-worker JVM; not part of Phase 8 and not a strategy-performance analysis. |

## Other Documentation and Protocol Files

No document is classified as `HISTORICAL` or `DUPLICATED`: there are no old stage reports to preserve and no duplicate field/schema file to merge. No standalone Core, strategy, Tiny Pilot, or formal Pilot guide existed before this audit; audit and validation reports have now been added. Core and strategy specifications are owned by `SIMULATION_SEMANTICS.md` and `ARCHITECTURE.md`; benchmark protocol and schema are owned by `BENCHMARKING.md` and `CSV_SCHEMA_V2.md`.

The requested Tiny Pilot design needs 32 × 32 and 64 × 64 grids, three scenarios, at least two seeds, chunk sizes 16/32, warm-up/measured ticks, and two repetitions. The planner API can represent one scenario per schedule, but `PilotMatrixCli` constructs the fixed Phase 6.1 defaults (100/250 grids, fixed occupancies/distributions, `DISTRIBUTED_ACTIVITY`, and fixed chunk sizes). It exposes no grid/scenario/occupancy/distribution/chunk-size options. Do not bypass the validator or label a different schedule as the requested Tiny Pilot.

## Ownership and Duplication

- `ARCHITECTURE.md` owns component/module structure; `SIMULATION_SEMANTICS.md` owns behavioral rules. Chunk implementation details are referenced by both at different levels and should not be copied into a third document.
- `BENCHMARKING.md` owns the workflow and timing interpretation; `CSV_SCHEMA_V2.md` owns exact fields and NA semantics.
- `VISUALIZER.md` owns user controls. The root README links to the index instead of duplicating the full controls and document descriptions.
- No historical report was found to merge or delete. Preserve future phase reports as dated validation records; do not rewrite them into current manuals.

## Consistency Checks

- Gradle project includes `simulation-core`, `benchmark`, `simulation-tests`, `visualizer`, and `benchmark-jmh`; module build files show Visualizer → Core + Benchmark, Benchmark → Core, tests → Core + Benchmark, and JMH → Core.
- `BenchmarkResultWriter.RUN_HEADER` / `TICK_HEADER` match the documented Schema V2 field lists.
- `PilotMatrixCli` options/defaults were inspected directly. Phase 6.1 defaults are available; Tiny Pilot factor customization is not exposed by the CLI.
- Visualizer entrypoint is `DesktopLauncher`; interactive mode constructs `FallingSandAppV2`. Current controls and implementation were checked directly. The debugger launch attempt for `--smoke-test` failed with exit code 127 because no system `gradle` executable is available to that launch path; it was not retried through another launcher.
- Automated unit-test results do not validate native window focus behavior or an interactive desktop session.

## Unresolved Documentation Work

- Complete native-window smoke/focus and long-running manual checks; those cannot be inferred from unit tests or the overhead CSV.
- Add a tested Pilot planning interface or another explicit supported way to serialize the requested Tiny Pilot schedule; document it before execution.
- Do not describe the exploratory closure check as a Tiny Pilot, formal experiment, or completed data delivery. Formal experiments still require the appropriate clean, committed baseline and saved schedule.