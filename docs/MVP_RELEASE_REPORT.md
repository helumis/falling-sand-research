# MVP Release Report

Release review date: 2026-12-08  
Repository: `/Users/hanklin/Documents/學/研/Java/mvp`  
Decision: **RELEASE READY WITH KNOWN LIMITATIONS**

## 1. Project Overview

A Java 25 research platform for deterministic 2D falling-sand simulation and controlled comparison of three update strategies. The release includes the simulation Core, a headless experiment runner, a LibGDX visualizer, and reproducibility/provenance support. This report validates delivery and data integrity only; it contains no statistical interpretation or strategy-performance conclusion.

## 2. Delivered Components

- `simulation-core`: primitive row-major Grid, material registry/rules, event-keyed randomness, deterministic conflict resolution, snapshots, hashes, and the three update strategies.
- `benchmark`: headless configuration, deterministic initial-state generation, warm-up/restore, measured runs, Schema V2 CSV, environment metadata, and Git provenance gates.
- `simulation-tests`: Core, strategy-equivalence, determinism, Snapshot, Benchmark, and Pilot tests.
- `visualizer`: LibGDX/LWJGL desktop application, public-Core controller, Grid renderer, viewport/brush/clock, Snapshot UI integration, and optional coordinate diagnostics.
- `benchmark-jmh`: separate low-level JMH module.

## 3. Architecture

Gradle includes `simulation-core`, `benchmark`, `simulation-tests`, `visualizer`, and `benchmark-jmh`. Benchmark depends on Core; Visualizer depends on Core and Benchmark; tests depend on Core and Benchmark; JMH depends on Core. Core has no external runtime dependency on LibGDX. Benchmark has no Visualizer dependency. Visualizer rendering is outside strategy Tick timing; CSV and state hashing are also outside that timing boundary.

## 4. Simulation Capabilities

Built-in materials are AIR, WALL, SAND, and WATER. Tick semantics use read-current-state → generate intents → deterministic conflict resolution → apply. Full Grid, Dirty Cell, and Chunk + Dirty Cell share material rules and randomness; strategies differ in candidate scheduling. Grid coordinates are Y-up and storage is row-major. The GridSnapshot and versioned SnapshotArchive preserve state needed for restoration; state hashes use FNV-64 and SHA-256 archive validation.

## 5. Visualizer

The desktop entrypoint is `DesktopLauncher`; interactive mode constructs `FallingSandAppV2`. Controls cover material painting/erasing, pause, single-step, reset/randomize, three strategies, pan/zoom, brush shape/radius, Snapshot save/load, and diagnostics overlays. The Grid is fixed at 160 × 90; F3 uses Chunk size 32. The UI displays render FPS and requested Ticks/s, not a measured actual TPS.

The hidden native LibGDX/LWJGL GL-context smoke previously passed. The configured VS Code F5 profile and Wrapper prelaunch task were inspected, and the Wrapper task ran successfully. The named F5 profile was not directly launched via F5, and visible GUI interaction has not been manually verified.

## 6. Benchmark Capabilities

The runner records Run- and Tick-level Schema V2 CSV, initial/final hashes, actual occupancy and activity metrics, execution order, timing, environment, and Git revision state. Formal mode requires a committed clean worktree. Pilot planner/replay/validator and `.fssnap` archives are available. No complete Tiny Pilot or formal experiment matrix was run in this release closure.

## 7. Reproducibility

The CLI records seed, scenario, distribution, dimensions, ratios, strategy order, JDK/JVM/OS/CPU/GC, Git state, semantics/generator/schema versions, and hashes. The small closure run below was explicitly exploratory because the worktree is dirty. It is not a formal experiment. Ordinary CLI runs store initial/final hashes but do not archive the original Grid bytes; Pilot Schedule workflows provide `.fssnap` archives.

## 8. Automated Test Results

- `./gradlew test --rerun-tasks --no-daemon`: 95 JUnit cases; 94 passed, 1 opt-in diagnostics-overhead test skipped, 0 failed.
- `./gradlew build --no-daemon`: BUILD SUCCESSFUL, 18 tasks up-to-date after the forced test run.
- The skipped test is opt-in by design and was run separately earlier for the Phase 7.8 diagnostics-overhead check.
- No Gradle `clean` was run during this release closure.

## 9. Manual Acceptance

| Acceptance item | Status | Evidence |
| --- | --- | --- |
| VS Code F5 using `Falling Sand Visualizer` | NOT TESTED | Profile/config exists; no named F5 launch was performed this round. |
| Visible window and basic material/brush interaction | NOT TESTED | Unit tests and hidden GL smoke do not prove manual GUI behavior. |
| Resize, zoom, pan, coordinate interaction | NOT TESTED | Mapping/camera unit tests pass; no visible-window operation was recorded. |
| Clock controls and strategy switching | NOT TESTED | Automated controller/Core tests pass; visible GUI controls were not exercised. |
| Diagnostics overlay position/content | NOT TESTED | Coordinate collection/hash tests pass; overlays were not manually compared to a scene. |
| Snapshot chooser UI | NOT TESTED | Archive/controller tests pass; GUI chooser workflow was not operated. |
| Focus loss and regain | NOT TESTED | No native manual focus test was performed. |
| At least 10 minutes continuous visible operation | NOT TESTED | No long-duration desktop session was observed. |

Use [Phase 7.8 Validation](PHASE_7_8_VALIDATION.md) for the detailed manual checklist and fillable record. Do not treat NOT TESTED as PASS.

## 10. Benchmark Verification

A small exploratory CLI run completed:

- Experiment ID: `mvp-closure-smoke-20261208`.
- Configuration: 32 × 24 Grid, LOW_ACTIVITY, occupancy 0.10, CLUSTERED, seed 920261208, all three strategies, Chunk size 8, 10 warm-up ticks, 50 measured ticks, 2 repetitions, ROTATING order.
- Captured command:

	```zsh
	./gradlew :benchmark:run --args="--width 32 --height 24 --scenario LOW_ACTIVITY --material-occupancy-ratio 0.1 --distribution CLUSTERED --strategies FULL_GRID,DIRTY_CELL,CHUNK_DIRTY --chunk-size 8 --seed 920261208 --warmup 10 --ticks 50 --repetitions 2 --order ROTATING --experiment-id mvp-closure-smoke-20261208 --output experiments/results --allow-unversioned" --no-daemon
	```

	This experiment ID already exists and is non-overwritable; use a different ID to repeat the verification.
- Output: `experiments/results/mvp-closure-smoke-20261208/`.
- Manifest: `COMPLETED`, 6 Runs, `COMMITTED_DIRTY`, `git_working_tree_clean=false`, `unversioned_run=true`.
- Validation: 6 unique Run IDs, 300 complete Tick rows, all rows Schema V2, 50 consecutive ticks per Run, Chunk-only NA rules correct, candidate ratios and changed-cell counts valid, and initial/final hashes consistent across strategies within each repetition.
- This exploratory check is not a Tiny Pilot, formal matrix, or statistical analysis. No Snapshot archive was expected from the ordinary CLI path.

SHA-256 digests for the preserved output:

```text
acf16b8228b230f5aaa6f79bb2971a14814c3c845eba58d55db9a5569b6343af  experiment-status.properties
c5f829d820233fda1dc42e5b8a391b181a92ccfe03144dc943fce75d1320abe2  run-level.csv
1a09cc63c6624cf42cb6ad17611d35b87a3afd14086f4ac354377aa98b3f9430  tick-level.csv
```

## 11. Documentation

- [Documentation Index](README.md) is the docs entry point.
- [Architecture](ARCHITECTURE.md) and [Simulation Semantics](SIMULATION_SEMANTICS.md) own architecture and Core rules.
- [Visualizer Controls](VISUALIZER.md) owns UI operation and demo steps.
- [Benchmarking Guide](BENCHMARKING.md) owns CLI/workflow/timing; [CSV Schema V2](CSV_SCHEMA_V2.md) owns exact fields.
- [Documentation Audit](DOCUMENTATION_AUDIT.md), [Phase 7.8 Audit](PHASE_7_8_AUDIT.md), and [Phase 7.8 Validation](PHASE_7_8_VALIDATION.md) record audit evidence and remaining manual gates.
- No duplicate `BENCHMARK.md` or `EXPERIMENT_PROTOCOL.md` was created because the existing Benchmarking Guide covers those topics.

## 12. Known Limitations

- The Phase 7.8 manual GUI acceptance gate remains **BLOCKED** until visible F5 operation, focus loss/regain, and the 10-minute run are recorded. The overall MVP release decision below does not mean those manual tests passed.
- F5 named-profile execution, visible GUI interaction, focus loss/regain, overlay visual correctness, and 10-minute stability remain untested.
- The Visualizer UI uses a fixed Grid size and fixed Chunk size 32 for the CHUNK_DIRTY shortcut.
- The displayed simulation speed is requested Ticks/s, not measured actual TPS.
- Focus loss does not automatically pause; long-frame processing is capped and excess accumulated time is dropped.
- The worktree is dirty, so formal experiments are correctly blocked by the provenance gate.

## 13. Deferred Work

- Complete native F5 and visible-GUI manual acceptance, including focus and long-duration stability.
- Complete Tiny Pilot only after its schedule can express the agreed design and the required formal baseline exists.
- Run the formal experiment matrix only from a clean committed source revision and validated schedule.
- Perform independent statistical analysis outside this release workflow.

## 14. Git Provenance

- Repository: `/Users/hanklin/Documents/學/研/Java/mvp`.
- Branch: `main`.
- HEAD: `8624708a6cab73c5ceb1b8001aa6d3631ba48280` (`feat(benchmark): complete pilot preflight infrastructure`).
- Working tree: dirty with pre-existing and current uncommitted changes. No files were staged or committed by this release closure.
- Exploratory run source revision: same HEAD, `COMMITTED_DIRTY`; Git diff hash is recorded in its manifest.

## 15. Final Release Decision

**RELEASE READY WITH KNOWN LIMITATIONS**. The project builds, automated tests pass, the benchmark CLI completes and validates a small reproducibility run, and the Wrapper/native hidden-context Visualizer smoke evidence exists. This is not a claim that the visible GUI or the complete Phase 7.8 manual acceptance passed. Complete the NOT TESTED GUI checklist before presenting the Visualizer as manually accepted. No formal Pilot or strategy-performance conclusion is included.
