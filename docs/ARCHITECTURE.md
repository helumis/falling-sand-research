# Architecture Overview

## Module Dependency Rules

```text
visualizer ──┬──► benchmark ──► simulation-core (zero external runtime dependencies)
             └────────────────► simulation-core
simulation-tests ─────────────► benchmark + simulation-core
benchmark-jmh ────────────────► simulation-core
```

- `simulation-core` MUST remain completely independent of LibGDX, LWJGL, and UI concerns.
- `benchmark` MUST run completely headless without GUI or rendering dependencies.
- `visualizer` interacts with `simulation-core` and `benchmark` via controller/service abstractions and renders in Y-up coordinates matching `simulation-core`.

## Coordinate System & Memory Layout

- **Coordinate System**: Y-up (`y = 0` at bottom, `y = height - 1` at top). Gravity acts along `-Y` (`y - 1`).
- **Grid Storage**: Row-major 1D primitive `byte[]` array indexed by `index = y * width + x` to maximize cache locality and avoid per-cell Java object allocation.

## Core Packages & Data Flow (`simulation-core`)

- `com.fallingsand.core.grid`: `SimulationGrid` (contiguous `byte[]` storage, bounds checks, snapshot/restore).
- `com.fallingsand.core.material`: `MaterialId`, `MaterialDef`, `MaterialRegistry` (O(1) array lookup), and `MaterialRules` (centralized read-only movement rule evaluator).
- `com.fallingsand.core.snapshot`: `GridSnapshot` (immutable state + `tickCount`) and `StateHasher` (FNV-1a 64-bit and SHA-256).
- `com.fallingsand.core.random`: `RandomSource`, `RandomEventType`, and `EventKeyedRandom` (stateless SplitMix64 event-keyed PRNG).
- `com.fallingsand.core.engine`:
  - `SimulationEngine`: orchestrates ticks, seed, strategy, snapshots, and `TickMetrics`.
  - `SparseIntentBuffer`: primitive-array conflict resolver with `O(touched)` reset and `MoveListener` hook for Phase 3/4 dirty wake-up.
  - `TickMetrics`: reusable in-place per-tick metric container.
- `com.fallingsand.core.strategy`: `StrategyType`, `UpdateStrategy`, `FullGridUpdateStrategy` (Phase 1–2 baseline), `DirtyCellUpdateStrategy` (Phase 3 double-buffered sparse active-set tracking).
- `com.fallingsand.visualizer`: `VisualizerController` owns UI-facing simulation commands through public `SimulationEngine` APIs; `GridRenderer` uploads the primitive Grid into one LibGDX texture; `GridViewport` maps screen/world positions to Y-up grid coordinates; `BrushStroke` provides continuous brush painting; `SimulationClock` separates render frames from Tick accumulation; `FallingSandAppV2` handles the current resizable application; `DesktopLauncher` starts LWJGL3 and smoke mode.
- `ChunkDirtyUpdateStrategy` (Phase 4 two-level scheduling) is also in `com.fallingsand.core.strategy`; it tracks only active chunks and the dirty cells inside those chunks.

### Tick Data Flow

```text
SimulationEngine.step()
  └─► UpdateStrategy.step(grid, tick, seed, random, registry, metrics)
        ├─► [Read + Intent] MaterialRules.computeTargetIndex(...)
        ├─► [Resolve]       SparseIntentBuffer.propose(src, dst, priority)
        ├─► [Apply + Hook]  SparseIntentBuffer.applyAndReset(grid, moveListener)
        └─► [Metrics]       Populate TickMetrics
```

  ## Chunk + Dirty Cell Scheduling (Phase 4)

  `ChunkDirtyUpdateStrategy` uses two levels of sparse scheduling; a chunk is not a request to scan its full area:

  1. **Active chunk layer**: `activeChunks[]` and `nextActiveChunks[]` contain only chunk IDs that have at least one queued cell. `inNextActiveChunk[]` (and its current-buffer counterpart) deduplicates chunk insertion in O(1).
  2. **Chunk-local cell layer**: flat primitive `activeCellsByChunk[]` and `nextCellsByChunk[]` arrays store only queued cell indices. Each chunk has a packed offset and a count; O(1) membership flags prevent duplicate cell insertion.
  3. Each tick traverses the current active chunk IDs and only the corresponding queued cell ranges. It delegates target selection, potential-move retention, dependency wake-ups, conflict resolution, and state application to the same `MaterialRules` and `SparseIntentBuffer` used by the other strategies.
  4. A move or external mutation wakes dependent cells using the Phase 3 material dependency rule. Every woken cell is mapped to its own chunk, so a previously inactive neighboring chunk is scheduled without scanning all chunks. Empty next-cell lists do not schedule a next-tick chunk.
  5. Cell and chunk buffers are swapped after application. Candidate-cell counts are queued-cell counts, not `activeChunkCount * chunkSize * chunkSize`; processed chunks are reported separately.

  Chunk IDs are stable and row-major over the chunk grid: `chunkId = chunkY * chunkCols + chunkX`. Chunk dimensions are clipped at grid edges. Supported research configurations include chunk sizes 8, 16, 32, 64, and 128; dimensions need not be multiples of the selected size.

  ### Primitive Storage and Memory Trade-offs

  The cell queues and membership flags use two cell-index `int[]` buffers plus two `boolean[]` membership arrays (about 10 primitive bytes per grid cell, excluding array headers). Chunk metadata uses two chunk-ID `int[]` queues, two per-buffer cell counts, one packed-offset array, and two chunk membership arrays (about 22 primitive bytes per allocated chunk). The shared intent resolver adds approximately 21 primitive bytes per cell of capacity. These are implementation estimates, not measured heap or GC results; array headers, object headers, alignment, and any JVM/runtime effects are excluded. The cell-list buffers reserve total-grid capacity and divide it into per-chunk slices sized to each chunk's actual area, including clipped edge chunks.

  For example, on a 65 × 49 grid (3,185 cells), the current primitive-array estimate by chunk size is:

  | Chunk size | Chunk count | Estimated primitive-array bytes |
  | ---: | ---: | ---: |
  | 8 | 63 | 100,121 |
  | 16 | 20 | 99,175 |
  | 32 | 6 | 98,867 |
  | 64 | 2 | 98,779 |
  | 128 | 1 | 98,757 |

  Smaller chunks increase per-chunk metadata; larger chunks reduce that metadata but do not change the reserved cell queue capacity. This is not a zero-GC claim; JFR and GC-log measurements remain necessary.

  `TickMetrics` distinguishes queued `candidateCells`, actually evaluated movable `activeCells`, scheduled `processedChunks`, chunks containing movable candidates (`activeChunks`), wake-up calls, cell/chunk deduplication, and buffer expansions. This permits sparse work to be compared without treating a chunk as a full chunk-sized candidate scan.

  ## Headless Benchmark Runner (Phase 5)

  The `benchmark` module depends on `simulation-core` only and has no LibGDX/rendering dependency. The runner is separated into:

  - `benchmark.config`: immutable `BenchmarkConfig`, `BenchmarkScenario`, `SpatialDistribution`, and `StrategyOrder`.
  - `benchmark.scenario`: `InitialStateFactory`, which deterministically creates the starting grid and shared immutable `GridSnapshot`.
  - `benchmark.runner`: `BenchmarkRunner` orchestrates repetitions and strategy ordering; `BenchmarkExecutor` initializes a fresh engine, warms up, restores the snapshot, measures ticks, and verifies state hashes; `CliBenchmarkMain` parses CLI options.
  - `benchmark.metrics`: preallocated primitive `BenchmarkMetrics` buffers and `PercentileCalculator`.
  - `benchmark.result`: immutable `BenchmarkSummary` and `BenchmarkRunResult`.
  - `benchmark.environment`: `BenchmarkEnvironment` records runtime/JVM/OS/GC metadata and Git revision state.
  - `benchmark.export`: `BenchmarkResultWriter` streams each completed Run to V2 partial CSVs, publishes final CSVs only when the experiment completes, and maintains a lifecycle manifest.

  Each repetition creates one snapshot, then runs the requested strategies from fresh engines with the same seed and snapshot. Warm-up is followed by `SimulationEngine.restore(snapshot, seed)`, restoring grid and tick count and reinitializing strategy tracking. Because `EventKeyedRandom` is stateless and keyed by seed/tick/events, continuation after restore is reproducible. Strategy order may be fixed, rotated across repetitions, or deterministically shuffled. Final hashes are compared across the strategies in each repetition.

  Material occupancy and initial potential-active ratios are recorded separately using actual material counts and the full Grid size as denominator. Per-Tick candidate ratio is also recorded, but candidate definitions remain strategy-specific. Schema Version 2 uses explicit metric names, NA for non-applicable chunk-only values, and exact ordered headers documented in [CSV_SCHEMA_V2.md](CSV_SCHEMA_V2.md).

  Formal CLI runs require a Git commit and empty `git status --porcelain --untracked-files=all`. Exploratory runs are allowed but are marked `unversioned_run`; Git state is never fabricated. Initial/final hashes verify regenerated state. Normal benchmark CLI runs keep the initial snapshot in memory; exact initial bytes are archived only by the separate Phase 6.1 Pilot workflow, not by ordinary V2 CSV output.

## Optional Coordinate Diagnostics

`SimulationEngine` owns an optional primitive `DiagnosticCollector`. When disabled, no collector is attached to the strategy and the normal core/benchmark path is unchanged. Enabling diagnostics through `setDiagnosticsEnabled(true)` creates a `PrimitiveDiagnosticCollector`, attaches it to the active strategy, and records candidate, active, wake-up, successful-move destination, processed-chunk and active-chunk coordinates.

`diagnosticSnapshot()` returns a detached `PrimitiveDiagnosticCollector.DiagnosticSnapshot` with copied primitive arrays for the latest tick. The record's array accessors expose mutable arrays, so consumers should treat them as read-only. Diagnostic callbacks run inside `UpdateStrategy.step()` and therefore add to `tickTimeNs` when enabled; standard benchmark execution leaves diagnostics disabled. Snapshot array copying occurs after the strategy timer stops, although it adds to the visualizer's overall frame work. Diagnostic timings are not comparable to ordinary benchmark results.

  Tick buffers are processed and released per Run by the CLI session. CSV writes occur after Run/Tick timing stops. JVM heap/GC observations remain approximate and are not per-Strategy memory measures. The existing `SimulationEngine.step()` timer encloses `UpdateStrategy.step()` only; Engine metric reset, Tick Count update, post-step copy, hashing, and CSV are excluded. Independent JVM forks, JMH, JFR, allocation rate, multithreaded benchmarking, and GUI measurements remain out of scope.

## Phase 6.1 Pilot Preflight

Pilot planning adds no simulation dependency. `PilotSchedulePlanner` generates a CSV Schedule and one versioned `.fssnap` file per unique workload block. Each Schedule row has the exact Grid, occupancy, scenario, distribution, seed, Strategy set, Chunk Size, warm-up/measured ticks, execution order and source/environment fingerprint. `PilotMatrixRunner` reloads the archive, rechecks it against the Schedule and current environment, executes via `BenchmarkRunner.runFromInitialState`, and validates lifecycle manifests plus V2 Run/Tick CSVs. Snapshot I/O and hash verification occur outside strategy Tick timing.
