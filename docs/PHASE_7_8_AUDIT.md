# Phase 7.8 Visualizer Research Audit

Audit date: 2026-12-07. This report separates source-level findings from runtime validation. A passing unit test does not imply a native interactive-window check passed.

## Repository and Runtime

- Branch: `main`; current HEAD: `8624708a6cab73c5ceb1b8001aa6d3631ba48280` (`feat(benchmark): complete pilot preflight infrastructure`). The worktree is dirty; see `git status --short --branch` before any formal run.
- Modules: `simulation-core`, `benchmark`, `simulation-tests`, `visualizer`, and `benchmark-jmh`. `visualizer` depends on Core and Benchmark; Benchmark depends on Core; tests depend on Core and Benchmark; JMH depends on Core.
- Runtime observed from Gradle: Java 25.0.2+10-LTS-69, Oracle Corporation HotSpot, macOS 27.0.1 ARM64, Apple M4 Pro, 12 processors. Gradle wrapper is 9.9.3. The recommended Temurin JDK has not been used for this audit.
- `./gradlew build --rerun-tasks --no-daemon`: successful, 18 tasks executed; 94 tests passed.
- The original debugger launch used `/visualizer` as its workspace root. That module directory has no `gradlew`; the Java tooling attempted `gradle classes` and failed with exit code 127 because system Gradle is not installed. The correct root-level task `./gradlew :visualizer:classes --no-daemon` passes. A root-workspace Java Debugger smoke launch then started successfully, and the Gradle Wrapper smoke task created a LibGDX 1.14.2 / LWJGL 3.4.3 context using Metal GL 2.1 on macOS ARM64. The named F5 profile's automatic prelaunch-to-debugger chain was not directly invoked in this environment; it is configured in `.vscode/launch.json` and the referenced task was run separately.

## Source Findings

### Diagnostics

Diagnostics are collected from strategy execution, not inferred from aggregate metrics. `FullGridUpdateStrategy`, `DirtyCellUpdateStrategy`, and `ChunkDirtyUpdateStrategy` call the collector at candidate/active-cell and move sites; the chunk strategy also reports processed/active chunk IDs. Wake-up coordinates are emitted when a next-active cell is queued. The new [`DiagnosticsTest`](../simulation-tests/src/test/java/com/fallingsand/tests/DiagnosticsTest.java) checks actual coordinates against TickMetrics, a source/destination pair, chunk ID 3 for the selected 8-cell chunk, and ON/OFF final-hash equality for all three strategies over a 16 × 16, 50-Tick workload.

With diagnostics disabled, `SimulationEngine` has no collector and strategies skip coordinate appends. There are still null checks at instrumented sites; zero-overhead is not claimed. `BenchmarkRunner` does not enable diagnostics. When enabled, callbacks execute inside `UpdateStrategy.step()` and contribute to `tickTimeNs`; copying the diagnostic snapshot arrays happens after that timer. The returned record is detached from the collector but its primitive arrays are mutable to callers.

### Snapshot and Strategy Switching

`SnapshotArchive` stores format version, dimensions, Tick Count, Seed, raw material bytes, FNV-64 state hash, and SHA-256. Reads reject bad magic/version, invalid dimensions/count, file-size mismatch, unknown material IDs, truncation/trailing bytes, and hash mismatch before the controller restores Core state. The Visualizer test now checks archive-save → continue 25 Ticks versus archive-load → continue 25 Ticks, including Tick Count and final hash. A corrupt-load test checks Grid bytes, Tick Count, Seed, and hash remain unchanged. Core archive tests additionally cover unsupported version, truncation, unknown materials, and corrupted hash.

Strategy switching calls `SimulationEngine.setStrategy()`, which initializes tracking on the existing Grid; it does not intentionally mutate Grid bytes, Tick Count, or Seed. The Visualizer test now cycles repeatedly through all three strategies and checks those values. Benchmark tests separately cover same-Snapshot/Seed continuation equivalence across strategies.

The desktop file chooser runs on Swing's Event Dispatch Thread. The current implementation now posts archive save/load and Core restore work to the LibGDX application thread, avoiding concurrent Core mutation/read while render ticks execute. This thread handoff is source-reviewed and controller tests pass; the actual chooser workflow has not been manually exercised.

### Coordinates, Brush, Clock

`GridViewport.worldToGrid()` uses increasing world Y as increasing Grid Y, rejects points outside the half-open viewport, and clips valid points to the Grid bounds. Tests cover a non-square 160 × 90 Grid and camera-matrix round-trip under pan/zoom. Brush tests cover Circle/Square radius and Bresenham continuity; an earlier vacuous diagonal assertion was replaced with point-count and 8-connected-neighbor assertions. Brush writes are routed through bounds-checking `VisualizerController.paint()`.

`SimulationClock` accumulates frame delta, executes at most 20 Ticks per frame, and discards residual time when the cap is reached. The app resets it on explicit pause toggle, single-step, reset, speed change, and strategy change. `N` explicitly pauses then performs one Core step. The UI labels render FPS separately from configured `Speed`; it does not report measured actual TPS.

## Corrections Made During Audit

- Reserved `[` / `]` for brush radius and `-` / `=` for speed; previously the bracket keys changed both.
- Routed UI archive operations to the LibGDX application thread after file selection.
- Updated the displayed initial-state hash when an archive is loaded.
- Added direct diagnostic-coordinate and ON/OFF state-equivalence coverage.
- Added camera matrix, long-frame cap, archive continuation/atomicity, and repeated strategy-switch coverage.
- Corrected documentation for module dependencies, diagnostic timer inclusion, mutable diagnostic arrays, current shortcuts, and known limitations.
- Added `.vscode/tasks.json` and `.vscode/launch.json` using the repository Wrapper, Visualizer project classpath, native-access flag, and macOS first-thread flag; updated `.gitignore` to track only those two VS Code configuration files.

No material rule, random event, conflict-resolution rule, or strategy scheduling semantics were changed.

## Outstanding Risks

- Native GL/window-context initialization is verified by hidden smoke. Visible interactive-window rendering and controls are not manually verified.
- The opt-in OFF/ON timing experiment has been run for all three strategies at 32² and 64², with three paired repetitions and 500 measured Ticks per run. It records per-run median/P95 Tick time, total Tick time, wall runtime, copied diagnostic payload bytes, and state hashes in [`phase7-8-diagnostics-overhead.csv`](../experiments/analysis/phase7-8-diagnostics-overhead.csv). The harness asserts paired ON/OFF final-hash equality. This is a small single-JVM instrumentation check, not formal strategy benchmarking and not evidence for a performance conclusion.
- No interactive focus-loss test has been run. The app does not automatically pause on focus loss; long frame delta is capped at 20 Ticks and excess time is dropped.
- No long-running desktop workflow combining repeated reset, archive save/load, material edits, and strategy switches has been observed. Existing long-running Core invariants/equivalence tests are not evidence of no GUI resource leak.
- Resize recalculates the viewport but resets camera pan/zoom; this is documented behavior, not a preserved-camera guarantee.
- Pilot CLI factor customization and clean formal provenance remain unresolved. Phase 8 is not eligible to start.