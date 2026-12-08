# Phase 7.8 Validation

Validation initially recorded 2026-12-07; post-reload and Phase 8 closure update: 2026-12-08. Status reflects only checks actually completed in this environment. Overall Phase 7.8 exit gate: **BLOCKED**.

## Exit Criteria

| Criterion | Status | Evidence / limitation |
| --- | --- | --- |
| Repository audit | PASS | Branch, HEAD, worktree, modules, test inventory, benchmark/Pilot tools, docs, and runtime were inspected; see [Phase 7.8 Audit](PHASE_7_8_AUDIT.md). |
| Post-reload Java classpath | PASS | On 2026-12-08, `BenchmarkScenario.java` and `BenchmarkConfig.java` reported no JDT errors; `StrategyType` resolved. Refreshed `benchmark/.classpath` includes `src/main/java` and `/simulation-core`; latest JDT log records classpath updates for all five modules. |
| Wrapper prelaunch task | PASS | VS Code task `Build Visualizer (Gradle Wrapper)` ran `./gradlew :visualizer:classes --no-daemon` from the repository root successfully. |
| Java Debugger smoke launch | PASS | Java Debugger started `DesktopLauncher --smoke-test` with the repository root workspace; the smoke process exited and no active debug session remained. The named F5 profile's preLaunchTask association was inspected but not invoked as one combined F5 action. |
| Named F5 profile end-to-end | NOT TESTED | `.vscode/launch.json` points to the successful root Wrapper task and Visualizer project. This environment did not expose a tool to select and execute that named configuration as a single VS Code F5 operation. |
| Native GL/window-context smoke | PASS | `./gradlew :visualizer:run --args=--smoke-test --no-daemon` reported `LibGDX=1.14.2`, `LWJGL=3.4.3+4`, `GL=2.1 Metal - 91.7`, macOS ARM64, Java 25.0.2 and exited successfully. This uses the Wrapper, not the Debugger, and creates a hidden native context. |
| Visible native GUI window | NOT TESTED | The smoke intentionally hides its window; no visible interactive session was manually operated. |
| Basic interaction (paint/erase/materials/brush/reset/randomize) | NOT TESTED | Unit tests cover controller, brush, and bounds behavior. No visible GUI mouse/keyboard session was manually operated. |
| Coordinate and brush unit checks | PASS | Y-up and half-open bounds, non-square Grid mapping, pan/zoom camera-matrix round-trip, Circle/Square radius, and Bresenham continuity tests pass. |
| Viewport and coordinate interaction | NOT TESTED | Mapping, camera matrix, and bounds unit tests pass; zoom/pan pointer mapping and coordinate overlay were not manually checked in the visible UI. |
| Window resize interaction | NOT TESTED | Source recalculates the viewport and resets camera position/zoom; no live-window resize exercise was performed. |
| Simulation clock checks | PASS | Explicit pause/reset accumulator test, exactly-one controller step, and 20-Tick long-frame cap pass. |
| Simulation clock interaction | NOT TESTED | Clock/controller unit tests pass; visible pause/resume/TPS/single-step behavior has not been manually observed. |
| Strategy switching interaction | NOT TESTED | Automated tests verify state preservation and Core strategy equivalence; live GUI switching has not been manually exercised. |
| Diagnostics overlay position/content | NOT TESTED | Core coordinate callbacks and ON/OFF state equivalence pass; visual cells/chunk outlines have not been compared against a live known scene. |
| Snapshot continuation reproducibility | PASS | Save, continue 25 Ticks, reload, continue 25 Ticks; Tick Count and final state hash match. Seed/hash metadata and Grid bytes are checked. |
| Failed-load atomicity | PASS | Corrupt archive leaves Grid bytes, Tick Count, Seed, and state hash unchanged. Archive format tests cover unsupported version, truncation, unknown material IDs, and corrupted hash. |
| Snapshot UI chooser workflow | NOT TESTED | Controller/archive tests pass; Swing chooser, UI status messages, and actual GUI save/load workflow were not operated. |
| Strategy switching | PASS | Repeated FULL_GRID → DIRTY_CELL → CHUNK_DIRTY switching preserves Grid, Tick Count, and Seed. Existing benchmark equivalence tests cover matching continuation hashes across strategies. |
| Diagnostic coordinate correctness | PASS | For each strategy, callback coordinates are checked against candidate/active/move metrics; the selected Chunk ID matches the actual chunk layout. |
| Diagnostics OFF/ON state hash | PASS | All three strategies match after 50 Ticks on the same 16 × 16 snapshot and seed. This is state-equivalence evidence only, not overhead measurement. |
| Diagnostics overhead experiment | PASS | Opt-in paired experiment completed: 32²/64², three strategies, OFF/ON, 3 repetitions, 500 warm-up + 500 measured Ticks each (36 rows). It records median/P95 Tick time, total Tick time, wall runtime, copied primitive payload bytes, environment, and hashes. All paired final hashes matched. Raw observations are in [`phase7-8-diagnostics-overhead.csv`](../experiments/analysis/phase7-8-diagnostics-overhead.csv); they are non-formal and excluded from Phase 8. |
| Long-running Visualizer stability | NOT TESTED | Existing Core long-running tests pass, but repeated desktop reset/save/load/switch workflows were not run; no memory-leak conclusion is made. |
| Full Gradle build | PASS | `./gradlew clean build --no-daemon`: BUILD SUCCESSFUL, 23 tasks (16 executed, 7 from cache). A forced full run immediately before it reported 94 passed, 1 opt-in test skipped, 0 failed. JDK emitted a native-access warning during camera math tests; it did not fail the build. |
| Dedicated Visualizer tests | PASS | `./gradlew :visualizer:test --no-daemon`: BUILD SUCCESSFUL; tests were up-to-date after the clean build. The forced full build had already executed all 10 Visualizer tests successfully. |
| Documentation update | PASS | Root README links to the docs index; per-document audit, index, Phase 7.8 audit, and this validation report are present. |
| Overhead checksum | PASS | `shasum -a 256 -c experiments/analysis/phase7-8-diagnostics-overhead.sha256` reports the CSV `OK`. |

## Test Summary

- Phase 8 closure run: `./gradlew test --rerun-tasks --no-daemon` executed 95 JUnit cases: 94 passed, 1 opt-in overhead test skipped, 0 failed. The explicit overhead experiment had already passed separately.
- Visualizer tests: 10 passed, including camera transform, brush continuity, Snapshot continuation/atomicity, clock cap, and repeated strategy switches.
- `./gradlew build --no-daemon`: BUILD SUCCESSFUL, 18 tasks up-to-date after the forced test run. No `clean` was run in Phase 8 closure.
- Debugger smoke: Java Debugger started the smoke main class from the repository root; the earlier module-root launch failed because it looked for system Gradle. A root-level Wrapper prelaunch task and named launch profiles are now configured. The named profile was not executed via F5 as a single action.
- Native smoke: the Gradle Wrapper created the hidden LibGDX/LWJGL GL context successfully and printed runtime/GL versions. This does not verify visible rendering or input.

## Phase 8 MVP Closure Reproducibility Check

- Experiment ID: `mvp-closure-smoke-20261208` (unique, non-formal exploratory run using `--allow-unversioned`; not a Tiny Pilot or formal matrix).
- Configuration: 32 × 24, LOW_ACTIVITY, 0.10 material occupancy, CLUSTERED, seed 920261208, FULL_GRID / DIRTY_CELL / CHUNK_DIRTY, chunk size 8, ROTATING order, 10 warm-up ticks, 50 measured ticks, 2 repetitions.
- Results: manifest `COMPLETED`, 6 unique Runs, 300 Tick rows, all rows Schema V2, each Run has 50 consecutive ticks. Initial/final hashes agree across strategies within each repetition. Candidate ratios, changed-cell counts, and Chunk metric NA rules passed checks. Manifest marks `COMMITTED_DIRTY` and `unversioned_run=true` with source HEAD and diff hash.
- Output: `experiments/results/mvp-closure-smoke-20261208/` (`run-level.csv`, `tick-level.csv`, `experiment-status.properties`). Ordinary CLI generation uses a deterministic initial state plus stored hashes; no `.fssnap` archive is produced by this run.
- SHA-256 `experiment-status.properties`: `acf16b8228b230f5aaa6f79bb2971a14814c3c845eba58d55db9a5569b6343af`.
- SHA-256 `run-level.csv`: `c5f829d820233fda1dc42e5b8a391b181a92ccfe03144dc943fce75d1320abe2`.
- SHA-256 `tick-level.csv`: `1a09cc63c6624cf42cb6ad17611d35b87a3afd14086f4ac354377aa98b3f9430`.

## Overhead Data Integrity

- Raw file: [`phase7-8-diagnostics-overhead.csv`](../experiments/analysis/phase7-8-diagnostics-overhead.csv), 37 lines (header + 36 measurements).
- SHA-256 sidecar: [`phase7-8-diagnostics-overhead.sha256`](../experiments/analysis/phase7-8-diagnostics-overhead.sha256).
- Digest: `55fca1bee5bf475eb5482270358c1e94aa2a6353c7e6606acba84f796b6552ab`.
- Environment: Java 25.0.2 Oracle HotSpot; macOS 27.0.1 ARM64; Apple M4 Pro, 12 processors; test worker max heap 512 MiB; G1 collectors. These are diagnostics-only observations, not formal benchmark provenance.

## Manual Validation Checklist

These are not marked passed. Complete them on a native desktop before closing Phase 7.8. The app runs on a fixed 160 × 90 Grid; the launch profile to use is **Falling Sand Visualizer**, not the hidden smoke profile.

1. In Run and Debug, select **Falling Sand Visualizer** and press F5. Confirm the prelaunch task completes, a visible window opens, and no launch/class/native errors appear.
2. Verify Grid/rendering. Select SAND with `3`, WATER with `4`, and WALL with `2`; paint with left mouse and erase with right mouse, including edges and just outside the Grid.
3. Toggle Circle/Square with `B`, adjust radius with `[` / `]`, and test continuous horizontal, vertical, shallow diagonal, and steep diagonal drags at slow and fast pointer speeds.
4. Verify controls: `Space` pause/resume, `N` one step, `R` reset, `E` randomize, and `F1`/`F2`/`F3` strategy selection. Check that the Grid and Tick Count remain usable through strategy changes.
5. Test mouse-wheel zoom, middle-button pan, coordinate readout with `C`, and window resize. Check pointer-to-Grid mapping, Y-up direction, cell boundaries, redraw artifacts, and the documented camera reset on resize.
6. Enable diagnostics with `D`; toggle candidates `J`, active cells `X`, wake-ups `V`, moves `K`, active chunks `Z`, and processed chunks `H`. Compare overlays against simple known scenes, then disable diagnostics.
7. Save with `S`, edit/reset, then load with `L`. Compare material layout, Tick Count, Seed and state hash. Try a corrupt or wrong-dimension archive and verify the live state remains intact.
8. While running, switch to another macOS app and return; repeat while paused and while a mouse button is held. Check for stuck input, continued drawing, pause-state changes, or a catch-up burst.
9. Run continuously for at least 10 minutes, exercising different TPS, pause/resume, all strategies, painting/erasing, diagnostics, and Snapshot save/load. Record start/end times, FPS, Tick Time, strategy, freeze/crash symptoms, and final operability. Do not treat FPS as benchmark data or claim absence of memory leaks.

## Manual Acceptance Record

No native GUI session has been operated by the agent. Record actual observations below; keep unperformed fields as `NOT TESTED` rather than inferring a pass from unit tests or the hidden smoke test.

| Field | Observation |
| --- | --- |
| Tester / date | NOT TESTED |
| Selected launch profile / F5 result | NOT TESTED |
| Start time / end time / elapsed duration | NOT TESTED |
| Grid size | 160 × 90 (confirm in window) |
| Strategies exercised | NOT TESTED |
| Requested TPS values | NOT TESTED |
| FPS at start / midpoint / end | NOT TESTED |
| Tick Time at start / midpoint / end | NOT TESTED |
| Freeze, crash, rendering or memory symptoms | NOT TESTED |
| Focus loss / regain observations | NOT TESTED |
| 10-minute run remained operable | NOT TESTED |
| Final Grid interaction check | NOT TESTED |

| Workflow | Result (PASS / FAIL / NOT TESTED) | Notes |
| --- | --- | --- |
| F5 launch and visible window | NOT TESTED | |
| SAND / WATER / WALL paint and erase | NOT TESTED | |
| Circle / Square, radius, continuous drag | NOT TESTED | |
| Pause / resume / single step / reset / randomize | NOT TESTED | |
| FULL_GRID / DIRTY_CELL / CHUNK_DIRTY switching | NOT TESTED | |
| Zoom / pan / resize / coordinate mapping | NOT TESTED | |
| Diagnostics overlays match known cells/chunks | NOT TESTED | |
| Snapshot save / load / failure handling | NOT TESTED | |
| Focus loss / regain | NOT TESTED | |
| Continuous run of at least 10 minutes | NOT TESTED | |

## Gate Decision

Phase 7.8 is **BLOCKED** because the named F5 configuration has not been invoked end-to-end, the visible interactive window and its controls have not been manually verified, OS focus-loss behavior is untested, and the 10-minute stability run has not been performed. The hidden native GL smoke passed. The diagnostics overhead measurement is complete but limited to a small single-JVM check. Do not create the Git baseline commit or begin Tiny Pilot until the remaining validation gaps are addressed. The current worktree is also dirty, so it cannot satisfy the formal Git gate.

## Next Actions

1. In VS Code, select **Falling Sand Visualizer Smoke Test** and press F5. Confirm the prelaunch task is run, the Debug Console reports LibGDX/LWJGL/GL versions, and the process exits without class/native errors.
2. Select **Falling Sand Visualizer** and press F5. Manually complete the interaction, viewport, clock, strategy, diagnostics, Snapshot, and focus-loss checklist above; report observations rather than inferring them from source.
3. Keep the visualizer running for at least 10 minutes while exercising the requested operations. Record start/end time, strategies/TPS, crashes/freezes, visible anomalies, and final operability.
4. Update this report only with the observed outcomes. Re-run the exact build/test/checksum commands and `git diff --check`. Do not commit or begin Tiny Pilot during this task.