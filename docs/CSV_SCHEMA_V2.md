# Benchmark CSV Schema V2

Both `tick-level.csv` and `run-level.csv` carry `schema_version=2` in column 1. V2 uses clarified metric names and actual ratios; V1 files remain a different format and must not be interpreted by V2 column semantics. In particular, V1 `active_ratio` was material occupancy and V1 `changed_cells` was successful moves. V2 does not reuse either ambiguous name.

## Tick-level CSV — exact header order

```text
schema_version,experiment_id,run_id,run_status,repetition,total_repetitions,strategy_set,execution_order_mode,execution_order_index,seed,scenario,scenario_sand_share,strategy,grid_width,grid_height,initial_grid_cells,chunk_size,material_occupancy_ratio,per_tick_candidate_cell_ratio,spatial_distribution,tick,tick_time_ns,candidate_cells,evaluated_movable_cells,successful_moves,changed_grid_cells,active_chunks,processed_chunks,wakeup_calls,deduplicated_cell_additions,deduplicated_chunk_additions,buffer_expansions_this_tick,buffer_expansions_cumulative
```

- `material_occupancy_ratio` is the actual initial SAND + WATER count divided by `initial_grid_cells`.
- `per_tick_candidate_cell_ratio` is `candidate_cells / initial_grid_cells`. `candidate_cells` is Strategy-specific: Full Grid counts every Grid Cell; Dirty Cell counts queued Cell entries; Chunk + Dirty Cell counts queued Cell entries inside processed chunks. These are not equivalent instruction/work counts.
- `evaluated_movable_cells` is the count of non-AIR/non-WALL candidates actually evaluated during this Tick.
- `successful_moves` is the number of moves applied. `changed_grid_cells` is the number of distinct Grid positions changed by the Tick. Under current Apply semantics each winning move has a non-AIR source and an AIR destination from the pre-Tick state; conflict resolution prevents destination collisions and each source submits at most one move. Therefore moves have disjoint source/destination positions and change exactly two positions each. Tests compare reported values against actual before/after Grid bytes for all three Strategies.
- `processed_chunks` is the count of Chunk IDs in the active queue at Tick start and actually traversed. `active_chunks` is the subset of those traversed chunks that contained at least one movable candidate. A queued chunk with only stale/non-movable candidate entries can be processed while not counted as active. For non-Chunk strategies both fields are empty (NA), not zero.
- `wakeup_calls` counts Tick-internal wake-up callback invocations only. External `setCell()` wake-ups happen outside a Tick and are not included.
- `deduplicated_cell_additions` counts duplicate Cell queue insertions during the Tick. `deduplicated_chunk_additions` is only applicable to Chunk + Dirty Cell and is blank for other Strategies.
- `buffer_expansions_this_tick` counts new tracking-array and intent-buffer expansions that occur within this strategy step. `buffer_expansions_cumulative` is their combined count over the fresh strategy instance's lifetime, including initialization/restore setup before the measured interval. The per-Tick delta is zero when no expansion occurred.
- Rows are written after the core tick timer ends. In a streaming experiment directory, only rows for completed Runs are appended; the experiment manifest determines whether the whole experiment completed.

## Run-level CSV — exact header order

```text
schema_version,experiment_id,run_id,run_status,repetition,total_repetitions,strategy_set,execution_order_mode,execution_order_index,seed,scenario,scenario_sand_share,strategy,grid_width,grid_height,initial_grid_cells,chunk_size,material_occupancy_ratio,initial_material_cells,initial_sand_cells,initial_water_cells,initial_potentially_movable_cells,initial_potential_active_ratio,spatial_distribution,warmup_ticks,measured_ticks,initialization_time_ns,warmup_time_ns,total_measured_time_ns,mean_tick_time_ns,median_tick_time_ns,p95_tick_time_ns,p99_tick_time_ns,min_tick_time_ns,max_tick_time_ns,mean_tps,heap_used_before_bytes,heap_used_after_bytes,gc_count_delta,gc_time_ms_delta,jdk_version,jvm_vendor,jvm_name,jvm_arguments,operating_system,operating_system_version,os_architecture,cpu_model,available_processors,max_heap_bytes,garbage_collectors,git_commit_hash,git_working_tree_clean,source_revision_status,git_diff_hash,unversioned_run,simulation_semantics_version,generator_version,experiment_timestamp,initial_state_hash,final_state_hash
```

- `initial_material_cells = initial_sand_cells + initial_water_cells`; both ratios use the actual `initial_grid_cells` denominator. `initial_potential_active_ratio = initial_potentially_movable_cells / initial_grid_cells`; the numerator uses `MaterialRules.hasPotentialMove()` on the immutable initial layout. Distributions are intentionally allowed to produce different potential-active ratios at equal occupancy.
- `run_status` is `COMPLETED` for CSV rows. In-progress/failed Runs are recorded in the experiment status manifest, not represented as completed summary rows.
- Timing summary statistics use nanoseconds. Percentiles use linear interpolation at `p * (n - 1)`; exact decimal aggregates are emitted to avoid `double` precision loss near large values. `mean_tps = measured_ticks * 1e9 / total_measured_time_ns`.
- Chunk size and non-applicable chunk-only Tick metrics are empty fields. Unknown Git Boolean / GC values are empty where unavailable; text revision fields use `unavailable` or a specific status.
- Heap and GC fields are approximate JVM observations before/after one Run. They are affected by other JVM activity and are not precise per-Strategy memory/allocation costs.

## Experiment directory and completion protocol

Each CLI invocation uses a unique experiment ID (or the user-provided `--experiment-id`) and creates a new, non-overwritable subdirectory under the selected output parent. The directory contains:

- `experiment-status.properties`: atomically updated lifecycle/config/revision manifest, including experiment status, current run ID/status and completed-run count.
- `tick-level.csv.partial` and `run-level.csv.partial`: incrementally flushed V2 CSVs during execution.
- `tick-level.csv` and `run-level.csv`: published only after all expected runs complete and the writers close successfully.

A successful experiment has `experiment_status=COMPLETED`, all expected runs, and both final CSV files. An interrupted or failed experiment is marked `INCOMPLETE` / `FAILED`; partial CSV files may contain complete prior Runs or a truncated current write. Consumers must never treat `.partial` files or final-named files with a non-COMPLETED manifest as a complete experiment. Reusing an experiment ID fails instead of overwriting prior results. The manifest is the authority across the two-file publication boundary.

The legacy in-memory `BenchmarkRunner.run(config)` and `BenchmarkResultWriter.write(...)` helpers remain for small tests/convenience use, but the result-collecting Runner API has a total tick-sample cap and the direct writer uses `CREATE_NEW` rather than truncating existing CSVs. The CLI uses the streaming session API.

## Version/reproduction fields

`git_working_tree_clean` is derived from whether `git status --porcelain --untracked-files=all` returns no bytes; this covers staged, unstaged, deleted, and untracked files. Formal mode also requires a Git commit. Git command failure or indeterminate status rejects formal mode. `git_diff_hash` hashes staged and unstaged diffs plus readable untracked file paths/content when available. No fake commit IDs are generated.

`simulation_semantics_version` and `generator_version` are explicit implementation identifiers. Together with seed, dimensions, scenario/material composition, occupancy ratio, distribution, initial material counts, and initial State Hash they support regeneration and verification under matching code versions. The CSV records a hash, not the original Grid bytes. Ordinary benchmark output does not add a Snapshot archive; exact Grid/Snapshot bytes are archived only by the separate Phase 6.1 Pilot Schedule archive workflow.
