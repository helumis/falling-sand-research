# Simulation Semantics Specification

## 1. Coordinate System & Memory Layout

- **Coordinate System**: Y-up (`x` in `[0, width - 1]` left-to-right; `y` in `[0, height - 1]` bottom-to-top).
- **Gravity Vector**: `-Y` (`(x, y) -> (x, y - 1)`).
- **Memory Layout**: Contiguous 1D `byte[]` array using row-major indexing:
  `index = y * width + x`.

## 2. Five-Step Synchronous Tick Semantics

Every `UpdateStrategy` must execute the exact same logical semantics per tick:

1. **Read Current State**: All candidate evaluations read strictly from the pre-tick grid state.
2. **Generate Movement Intents**: `MaterialRules.computeTargetIndex(...)` emits at most one destination index `dst` per movable cell `src` (`dst == src` indicates no movement). The grid MUST NOT be modified in this step.
3. **Resolve Conflicts**: Intents `(src -> dst)` are submitted to `SparseIntentBuffer` with deterministic priority. Conflict resolution MUST NOT depend on iteration order or container ordering (`HashSet`/`HashMap`).
4. **Apply State Changes**: Winning `(src -> dst)` moves transfer `grid[dst] = grid[src]` and `grid[src] = MaterialId.AIR`, then reset only touched buffer slots.
5. **Update Metrics**: Populate reusable `TickMetrics` (`tickIndex`, `tickTimeNs`, `candidateCells`, `activeCells`, `changedCells`, `activeChunks`, `processedChunks`).

### Hard Guarantees & State Invariants (Phase 1–2)

- Each cell may move **at most once** per tick (duplicate `sourceIndex` proposals in `SparseIntentBuffer` throw `IllegalStateException`).
- Each destination cell may accept **at most one** incoming move per tick.
- Self-moves (`src == dst`) are rejected in `SparseIntentBuffer`.
- Only `AIR` cells may be destinations (`dst` is verified to be `AIR` prior to mutation; `SAND` and `WATER` do not density-swap in Phase 1–2).
- **Conservation Invariants**: Every successful move sets one `src` to `AIR` and sets one `AIR` `dst` to the moved material. Total counts of `WALL`, `SAND`, `WATER`, and `AIR` are strictly conserved across every tick.

## 3. Deterministic Conflict Resolution & Tie-Breaking

Every candidate move `(src -> dst)` receives a 64-bit priority:

```text
priority = random.conflictPriority(seed, tick, sourceIndex, destIndex)
```

When multiple sources contend for the same `destIndex`, the winner is chosen by a strict total order:

1. **Higher 64-bit signed `priority` wins**.
2. **Exact hash collision tie-breaker**: Smaller `sourceIndex` wins.
3. Since every `sourceIndex` may submit at most one intent per tick and all contenders for a bucket share the same `destIndex`, `(priority, sourceIndex)` guarantees a unique winner independent of submission order.

## 4. SparseIntentBuffer Design & Lifecycle

- **Backing Storage**: Primitive arrays (`int[] bestSource`, `long[] bestPriority`, `int[] touchedDestinations`, `boolean[] sourceRegistered`, `int[] touchedSources`) with no per-tick object allocations.
- **No Full-Grid Clear**: `bestSource` is initialized to `-1` once upon allocation/expansion. At the end of each tick, `reset()` clears only `touchedDestinationCount` and `touchedSourceCount` entries in `O(touched)` time.
- **Capacity Growth**: `ensureCapacity(grid.size())` pre-sizes the buffer during `UpdateStrategy.initialize(grid)` before benchmark timing starts. If capacity is exceeded dynamically, arrays grow and `expansionCount` is incremented for diagnostic tracking.

## 5. Event-Keyed Randomness & Determinism Scope

`EventKeyedRandom` applies SplitMix64 mixing over `(seed, tick, cellIndex, eventType)` and `(seed, tick, sourceIndex, destIndex)`.

**Determinism Guarantee Scope**:
- Identical `(initialSnapshot, seed, tickCount, rules)` reproduces identical cell states, material counts, and `StateHasher` hashes across repeated runs.
- `GridSnapshot` records `tickCount` alongside the immutable grid copy; `SimulationEngine.restore(snapshot)` restores both grid bytes and `tickCount` so post-restore continuation matches uninterrupted execution bit-for-bit.
- Note: Event-keyed randomness removes RNG call-order coupling, while full strategy equivalence additionally relies on the synchronous read-intent-resolve-apply pipeline and deterministic conflict resolution.

## 6. Dirty Cell Update & Wake-up Rules (Phase 3)

`DirtyCellUpdateStrategy` executes the exact same 5-step synchronous semantics (`Read Current State -> Generate Intents -> Resolve Conflicts -> Apply State Changes -> Wake-up -> Update Metrics`) using double-buffered primitive active lists (`activeCells`, `nextActiveCells`) and O(1) boolean membership arrays (`inActive`, `inNextActive`) swapped in `O(1)` at the end of each tick without full-grid `Arrays.fill()`.

### Sleep vs. Intent Distinction (Handling Tick-Dependent Randomness)

Because `EventKeyedRandom` is keyed by `tick`, a cell may fail to move on tick `t` (or a future stochastic rule may choose differently across ticks) while still having valid targets on tick `t + 1`. Therefore, `DirtyCellUpdateStrategy` distinguishes:

1. **Proposed Intent (`target != index`)**: Submitted an intent to `SparseIntentBuffer`. If it wins and moves, `dst` enters `nextActive` via `MoveListener`; if it loses contention, `ConflictLoserListener` immediately retains `src` in `nextActive` (so stale vacated `AIR` sources do not enter `nextActive`).
2. **Has Potential Move (`MaterialRules.hasPotentialMove(...)`)**: Checks rule-derived candidate availability independent of tick-dependent random choices:
   - `SAND`: at least one of `(x, y-1)`, `(x-1, y-1)`, `(x+1, y-1)` is `AIR`.
   - `WATER`: down/diagonal `AIR`, or (`dispersionRate > 0` and `(x ± 1, y)` is `AIR`).
   A cell is allowed to sleep (excluded from `nextActive`) **only** when `hasPotentialMove(...) == false`.

### Rule-Derived Wake-up Range (`MaterialRules.forEachDependentOnVacatedCell`)

Rather than hardcoding arbitrary offsets in `DirtyCellUpdateStrategy`, wake-up dependencies are derived from `MaterialRules` and `MaterialRegistry`:

1. **Vacated Source `src = (sx, sy)` (`src` became `AIR`)**:
   - Wakes `(sx + dx, sy + 1)` for `dx ∈ [-1, 1]` (covers `SAND` and `WATER` above/diagonally above).
   - When `WATER.dispersionRate() > 0`, wakes `(sx ± 1, sy)`.
   - *Why `±1` suffices for sleeping `WATER` despite `dispersionRate = 5`*: A sleeping `WATER` cell (`hasPotentialMove == false`) necessarily had both immediate horizontal neighbors `(wx ± 1, wy)` non-`AIR`, so unlocking it requires an immediate `±1` neighbor to become `AIR`. Any `WATER` cell that already had an open horizontal `AIR` neighbor was already active (`hasPotentialMove == true`) and retained across ticks—including when losing multi-step conflicts—via `ConflictLoserListener` and `hasPotentialMove`.
2. **Move Destination `dst = (dx, dy)`**:
   - `dst` receives the moved `SAND` or `WATER` cell and is added to `nextActive`.
3. **External Mutations (`onCellMutated`)**:
   - Enqueues `index` itself if movable and invokes `forEachDependentOnVacatedCell` with the active `MaterialRegistry`.
4. **Cross-Chunk Boundary Readiness (Phase 4)**:
   - Every woken coordinate `(nx, ny)` or destination `(dx, dy)` is mapped to its owning chunk and queues that chunk if not already scheduled, including when it was previously inactive.

## 7. Chunk + Dirty Cell Scheduling (Phase 4)

`ChunkDirtyUpdateStrategy` preserves the same synchronous material, random, intent, conflict, and apply semantics as Full Grid and Dirty Cell. Chunk size changes candidate organization only; it must not change grid state.

- The chunk grid uses `chunkCols = ceil(width / chunkSize)` and `chunkRows = ceil(height / chunkSize)`. The stable chunk identifier is `chunkY * chunkCols + chunkX`. Edge chunks use their actual clipped width and height.
- The current and next active chunk queues contain only chunks with queued cells. Chunk membership flags deduplicate additions in O(1).
- Each chunk owns a range in flat primitive current/next active-cell buffers. Only these cell indices are evaluated; an active chunk never causes an unconditional scan of its full area. Per-cell membership flags deduplicate insertions in O(1).
- Cross-chunk moves and wake-ups are mapped to the destination/dependent cell's chunk. `MaterialRules.forEachDependentOnVacatedCell` remains the sole source of dependency semantics, including WATER horizontal-spread dependencies. An inactive destination chunk is queued as soon as one of its cells is woken.
- The chunk queues and cell queues are double-buffered. A chunk with no next-tick cells is omitted from `nextActiveChunks`.
- Supported tested chunk sizes are 8, 16, 32, 64, and 128. Non-divisible grid dimensions and clipped edge chunks are tested explicitly.

`TickMetrics.candidateCells` counts queued cells, `activeCells` counts movable cells actually evaluated, `processedChunks` counts scheduled chunks traversed, and `activeChunks` counts traversed chunks that contained movable cells. Wake-up calls, deduplicated cell/chunk additions, next-active counts, and buffer expansions are reported independently. These values must not be conflated with total grid cells or chunk area.

The tracking memory estimate is based on allocated primitive-array capacities and excludes Java array/object headers and runtime overhead. At fixed grid size, the cell queues stay proportional to the number of cells; chunk metadata grows with chunk count, so smaller chunks have higher metadata cost. This estimate does not establish zero allocation or zero GC. Validate runtime behavior separately with JFR/GC logs before making such claims.

## 8. Benchmark Interpretation

The Phase 5 runner does not alter simulation rules. In CSV V1, `active_ratio` meant initial SAND/WATER occupancy, not the result of `MaterialRules.hasPotentialMove()`; that initial potential count was separate. V2 uses explicit names and retains strategy-specific candidate metrics. Timing and summary boundaries are documented in [BENCHMARKING.md](BENCHMARKING.md).

Phase 5.2 names the requested occupancy `material_occupancy_ratio` and the initial rule-derived ratio `initial_potential_active_ratio`, both over the full Grid Cell count. `per_tick_candidate_cell_ratio` is the current `candidate_cells / grid_cells`, but `candidate_cells` remains strategy-specific: a Full Grid scan counts every position while sparse strategies count queued entries. `evaluated_movable_cells` counts non-AIR/non-WALL candidates actually evaluated.

The V2 `successful_moves` value is the Apply move count. `changed_grid_cells` counts changed positions; current semantics guarantee two distinct changed positions per successful move because a winning source begins non-AIR, a destination begins AIR, each source proposes at most once, and destinations resolve to one winner. The three strategies are tested by comparing the before/after Grid bytes to this count. If future Apply semantics allow swaps, density exchanges, or overlapping mutations, this two-position relation must be revalidated and the metric should count actual writes instead.

For Chunk + Dirty Cell, `processed_chunks` is the number of active chunk queue entries traversed from the Tick-start queue. `active_chunks` is the subset that contained a movable candidate. A stale queued chunk with no movable cells can be processed but not active. Chunk metrics are not applicable (CSV empty/NA) for Full Grid and Dirty Cell. `wakeup_calls` counts Tick-internal wake-up callback calls; external mutation callbacks happen outside Tick timing and are not included. Expansion metrics distinguish this-Tick growth from cumulative growth over the Strategy's initialized lifetime.

V2 CSV fields are versioned and fully specified in [CSV_SCHEMA_V2.md](CSV_SCHEMA_V2.md); V1 `active_ratio` and `changed_cells` meanings must not be silently assigned to V2 names. Git commit and clean-state checks identify the source revision; initial state hashes verify regenerated inputs. Ordinary benchmark CSV does not archive the original Snapshot bytes; the separate Pilot replay workflow uses `.fssnap` archives. Runtime heap/GC observations are approximate JVM-wide values, not precise per-Strategy memory costs.

## 9. Optional Diagnostics (Phase 7.7)

Coordinate diagnostics are an observer, not part of the five-step synchronous tick semantics. `PrimitiveDiagnosticCollector` records indices for candidates, movable active cells, wake-ups, successful move destinations, processed chunks and active chunks only while `SimulationEngine.setDiagnosticsEnabled(true)` attaches the collector to the active strategy. The callbacks execute inside `UpdateStrategy.step()`, so enabled collection is included in `tickTimeNs`; the standard benchmark path leaves collection disabled. Copying a diagnostic snapshot happens after the strategy timer stops.

Disabling diagnostics detaches the collector and prevents coordinate appends. Diagnostic collection must not alter material movement, conflict resolution, state hashes or strategy equivalence. Snapshot arrays are detached copies but remain mutable to callers; consumers should treat them as read-only. Normal benchmark and non-visualizer runs leave collection disabled.
