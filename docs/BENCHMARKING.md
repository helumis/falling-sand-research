# Headless Benchmark Runner (Phase 5)

The `benchmark` module is a headless application that depends on `simulation-core`; it does not depend on LibGDX or the visualizer. It is separate from the optional low-level JMH module. The runner compares Full Grid, Dirty Cell, and Chunk + Dirty Cell using one immutable initial snapshot per repetition.

## Run the CLI

From the repository root:

```zsh
./gradlew :benchmark:run --args="--width 100 --height 100 --scenario LOW_ACTIVITY --material-occupancy-ratio 0.01 --distribution UNIFORM --strategies FULL_GRID,DIRTY_CELL,CHUNK_DIRTY --chunk-size 32 --seed 42 --warmup 100 --ticks 1000 --repetitions 3 --order ROTATING --output experiments/results"
```

Available grid-size presets are 100, 250, 500, 1000, and 2000 square. Custom positive dimensions are accepted for smoke tests. Chunk size must be 8, 16, 32, 64, or 128. It is applied only to `CHUNK_DIRTY`; its CSV field is blank for the other strategies. Strategy options are `FULL_GRID`, `DIRTY_CELL`, and `CHUNK_DIRTY`.

Other CLI options: `--width`, `--height`, `--scenario`, `--material-occupancy-ratio`, deprecated alias `--active-ratio`, `--distribution`, `--chunk-size`, `--seed`, `--warmup`, `--ticks`, `--repetitions`, `--order`, `--experiment-id`, `--formal`, `--allow-unversioned`, and `--output`. The two occupancy-ratio flags cannot both appear. Run `./gradlew :benchmark:run --args="--help"` for a concise option summary. Output is written to a new directory named by experiment ID under the selected output parent (default `experiments/results`); existing experiment IDs are never overwritten.

## Configuration and reproducibility

`BenchmarkConfig` holds dimensions, scenario, material occupancy ratio, spatial distribution, chunk size, seed, warm-up/measured tick counts, repetitions, strategy list, and strategy order. Scenario presets provide default material occupancy ratios and SAND/WATER composition; distribution remains an independent control. `EMPTY_WORLD` requires ratio zero. Other scenarios accept any ratio in `[0, 1]`.

The requested `material_occupancy_ratio` controls initial SAND + WATER placement. The requested count is `round(gridWidth * gridHeight * ratio)`; the output records the **actual** `initial_material_cells`, SAND count, WATER count, and actual occupancy ratio. `initial_potential_active_ratio` is the number of initial SAND/WATER cells for which shared `MaterialRules.hasPotentialMove()` returns true divided by the full initial Grid Cell count. It is not forced to match the requested occupancy ratio. Equal occupancy under different spatial distributions can yield very different potential activity; that difference is an experimental variable. `per_tick_candidate_cell_ratio` is candidate count divided by full Grid size, but candidate definitions remain strategy-specific.

Spatial modes are deterministic for the same dimensions and seed:

- `UNIFORM`: seed-shuffled cell order.
- `CLUSTERED`: cells nearest to four seeded centers are filled first.
- `SCATTERED`: positions are interleaved across a shuffled grid of 16 × 16 tiles.
- `STRIPED`: horizontal row bands are filled in order.
- `LOCALIZED`: cells nearest to one seeded center are filled first.

Scenario controls the default activity level and SAND share, not position. Defaults are `EMPTY_WORLD` 0%, `LOW_ACTIVITY` 1%, `LOCALIZED_ACTIVITY` 10%, `DISTRIBUTED_ACTIVITY` 25%, and `HIGH_ACTIVITY` 75%. These names are workload presets and do not force a matching spatial mode. The same seed, scenario, dimensions, ratio, and distribution recreate the same initial byte state under the same simulation implementation. Seeds are recorded in both output files. Initial and final 64-bit state hashes are recorded in run-level output; state hashing is outside tick timing.

Each repetition generates one initial snapshot, then every requested strategy receives a fresh engine with that same snapshot and seed. A strategy may be run in `FIXED` order, `ROTATING` order (balanced rotation between repetitions), or deterministic `SHUFFLED` order. After warm-up, the engine restores the snapshot, including its tick count; the event-keyed random source is stateless and uses the configured seed and restored tick. Restore parity is tested separately for all three Strategies; the runner verifies restoration and rejects a repetition if strategy final hashes differ.

Each experiment gets an `experiment_id`; each Strategy/repetition has a derived unique `run_id`. Output goes into a newly created experiment directory and refuses overwrite. A status manifest tracks experiment and current-run lifecycle. Tick and Run CSVs are flushed per completed Run into `.partial` files; final CSV names are published only after the expected run count completes. After interruption, incomplete/failed status plus partial files are not valid completed results. Consumers must require `experiment_status=COMPLETED` and both final CSV files.

Exploratory runs are allowed on an unversioned/dirty checkout, emit a warning, and set `unversioned_run=true`. Add `--formal` to require an available Git commit and empty `git status --porcelain --untracked-files=all`; failure or inability to determine state aborts the run. `--allow-unversioned` is an explicit override for exploratory use. It does not create a commit ID. A run records Git commit, clean status, source status, staged/unstaged/untracked diff hash when available, semantics version, generator version, and schema version.

## Timing and metric definitions

The simulation core's `TickMetrics.tickTimeNs` uses `System.nanoTime()` around `UpdateStrategy.step()`. It includes strategy-specific candidate discovery/iteration, activity/chunk management, movement intent generation, conflict resolution, grid mutation, dirty tracking, and wake-up work. It excludes engine metric reset and tick-count increment, metrics copying into the benchmark buffer, state hashing, snapshots, CSV, console output, UI/rendering, and summary calculations. The runner does not call `System.gc()`.

- `initialization_time_ns`: initial-state creation and snapshot generation plus per-strategy grid restore and engine/strategy initialization. The shared initial-state creation portion is included in each strategy row for that repetition.
- `warmup_time_ns`: wall-clock elapsed time around the warm-up `SimulationEngine.step(n)` calls. It is separate from measured time and is not included in timing statistics.
- `total_measured_time_ns`: sum of per-tick `tick_time_ns`, not outer loop wall time.
- `mean_tick_time_ns`: arithmetic mean of per-tick strategy-step times.
- `median_tick_time_ns`, `p95_tick_time_ns`, `p99_tick_time_ns`: linear interpolation at position `p * (n - 1)` after sorting tick durations.
- `mean_tps`: `measured_ticks * 1e9 / total_measured_time_ns`, not the mean of per-tick reciprocals.
- `candidate_cells`: Full Grid reports all grid cells; sparse strategies report queued candidates. It is Strategy-specific, not a common traversal-work count.
- `evaluated_movable_cells`: non-AIR/non-WALL candidates actually evaluated during the Tick.
- `successful_moves`: successful Apply moves. `changed_grid_cells`: actual distinct grid positions changed. Under current Apply semantics each successful move changes distinct source and destination positions; all three strategies are tested against before/after Grid bytes.
- `processed_chunks`: number of active Chunk queue entries taken at Tick start and traversed. `active_chunks`: subset of traversed Chunks containing at least one movable candidate. A stale/non-movable-only queued Chunk can be processed but not active. Both fields are NA for non-Chunk strategies.
- `wakeup_calls`: in-tick wake-up callback calls. External mutations made outside a tick do not contribute to this per-tick counter.
- `deduplicated_cell_additions`: duplicate cell additions; chunk deduplication is separately recorded as `deduplicated_chunk_additions` and NA for non-Chunk strategies.
- `buffer_expansions_this_tick`: new tracking/intent buffer expansions during the Strategy step. `buffer_expansions_cumulative` is their total since this fresh Strategy instance was initialized; it includes initialization/restore allocations and stays constant during ticks with no growth.

Tick metrics are copied immediately from the core's reusable `TickMetrics` object into preallocated primitive arrays, after the core tick timer has stopped. No grid scan is added for metric collection.

The metric buffer reserves one `long[]` and eleven `int[]` arrays (approximately 52 primitive bytes per measured tick, excluding array headers). Summary computation also creates a transient `long[]` of tick durations (8 bytes per sample) which is discarded after the Run. Thus peak per-Run primitive payload during summary is approximately 60 bytes per measured Tick, plus array headers/JVM objects. The CLI streams and releases each Run's buffer after CSV output. A single Run is limited to 2,000,000 measured ticks (about 104 MB for retained metrics and up to 16 MB transient summary input); large experiment matrices are written Run-by-Run, without retaining every Tick array. The legacy list-returning Runner API is capped at 100,000 total tick samples.

## CSV output

Both files use **Schema Version 2**, recorded in the first column. V2 replaces ambiguous V1 names; V1 and V2 must not be mixed or have columns silently reinterpreted. The complete header order and definition of every field are in [CSV_SCHEMA_V2.md](CSV_SCHEMA_V2.md). CSV strings use RFC 4180-style quoting. Non-applicable chunk fields and unavailable values are empty cells. Each Run is written after its ticks have finished; CSV I/O does not occur inside a Tick Timer.

The run-level environment columns include JDK version, JVM vendor and arguments, OS name/architecture, available processors, maximum heap, GC names, Git revision/clean-state/diff metadata, semantics/generator versions, and experiment timestamp. A missing commit is `unavailable`, never fabricated. Runtime heap-used and GC count/time observations are approximate before/after samples around one Run; they may include unrelated JVM activity, prior JIT work, heap expansion, and background GC. They are not per-Strategy memory cost or per-tick allocation. Peak heap is not sampled and no allocation rate is reported. Same Seed/config reproduces initial bytes for the same generator semantics; it does not make different JVMs or environments identical. The initial hash validates regenerated state. Ordinary benchmark CLI runs keep the initial snapshot in memory and do not add a Snapshot archive to the experiment directory; Phase 6.1 Pilot planning/replay creates and validates separate `.fssnap` archives.

## Limitations

- Results depend on JVM/JDK, machine state, thermal/power conditions, background load, and process environment. Strategy order supports fixed, rotating, and seeded shuffling but cannot eliminate OS/JIT noise.
- Material occupancy and potential-active ratios are distinct; spatial distribution can change potential activity at equal occupancy.
- `tick_time_ns` follows the core's existing timer boundary around strategy work, rather than total public `SimulationEngine.step()` call latency.
- Environment heap/GC observations are coarse snapshots, not exact costs or allocation rates.
- The runner validates final-state equivalence per repetition but does not claim that any strategy is faster or more memory-efficient. Compare results statistically across grid sizes, activity ratios, distributions, chunk sizes, and repetitions.
- Independent JVM forks, JMH, JFR, allocation-rate analysis, multithreaded benchmarking, and GUI measurement are out of scope for Phase 5.2 and remain follow-up research work.

## Phase 6.1 Pilot Preflight

The headless CLI can create, replay, and validate a saved Pilot Schedule without executing the full matrix:

```zsh
./gradlew :benchmark:run --args="--pilot-plan experiments/configs/phase61.csv --pilot-id phase61-pilot --seeds 1101,2202,3303 --warmup 200 --ticks 500 --repetitions 1 --part-b-mode CHUNK_DIRTY_ONLY --allow-unversioned"
./gradlew :benchmark:run --args="--pilot-replay experiments/configs/phase61.csv --output-parent experiments/results --allow-unversioned"
./gradlew :benchmark:run --args="--pilot-validate experiments/configs/phase61.csv --pilot-output experiments/results/phase61-pilot"
```

Planning defaults are:

- Part A: two Grid sizes 100 × 100 and 250 × 250; occupancy 5%, 25%, 50%; UNIFORM, CLUSTERED, and SCATTERED; three seeds; FULL_GRID, DIRTY_CELL, and CHUNK_DIRTY at chunk size 32.
- Part B: the same workload blocks and exact Snapshot files; CHUNK_DIRTY at chunk sizes 8, 16, 32, 64, 128.
- Default comparison mode for Part B is `CHUNK_DIRTY_ONLY`. `ALL_STRATEGIES_PER_CHUNK_SIZE` is available for the higher-cost paired mode.

The Schedule CSV contains all factors, execution order, the environment fingerprint, one archive path per workload block, and expected run/experiment counts. A Schedule must include exactly one shared Part A row and complete Part B rows for every workload block. `CHUNK_DIRTY_ONLY` isolates Chunk Size; the all-strategy mode enables direct same-experiment strategy pairing at each Chunk Size but repeats Full/Dirty baselines five times and costs more JVM sequencing time.

Replay reads immutable `.fssnap` archives before execution. The archive format stores magic, format version, width, height, tick count, seed, Cell count, raw material bytes, FNV-64 Grid hash, SHA-256, and file size. Archive I/O and Snapshot loading occur outside simulation Tick timing. Replay rejects dimension, tick, seed, material-ID, hash, size, or environment mismatches. It does not implement independent JVM forking or JFR/allocation profiling.

Formal replay requires a Git commit and clean porcelain status. `--allow-unversioned` is only an explicit exploratory override and marks the result unversioned. The Schedule/Experiment manifest records JDK, JVM vendor/name/arguments, OS/version/architecture, CPU model, processor count, max heap, GC names, Git revision state, semantics/generator/schema versions, and timestamp.
