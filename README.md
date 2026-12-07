# FallingSandResearch — Java 2D Material Simulation & Performance Research Platform

A research-oriented 2D cellular material simulation and controlled performance benchmarking platform built in Java, featuring an interactive LibGDX visualizer and an isolated, deterministic simulation core.

## Research Focus

Comparing three Grid Update Strategies under identical simulation semantics, material rules, and deterministic event-keyed randomness. Chunk + Dirty Cell uses an active-chunk queue plus chunk-local dirty-cell queues; activating a chunk does not scan all cells in that chunk.

- **Full Grid Update** (Baseline)
- **Dirty Cell Update**
- **Chunk + Dirty Cell Update**

## Tech Stack

- **Language / JDK**: Java 25 (Eclipse Temurin 25 LTS)
- **Build System**: Gradle 9.9.3 (Kotlin DSL)
- **Testing**: JUnit 5 (`5.14.x`)
- **UI / Rendering**: LibGDX `1.14.2` + LWJGL3 `3.4.3`
- **Microbenchmarking**: JMH `1.37` for future low-level microbenchmarks; separate from the Phase 5 experiment runner.
- **Statistical Analysis**: R / Python

## Module Structure

- `simulation-core`: Pure Java simulation engine (no LibGDX or benchmark dependencies).
- `benchmark`: Headless, reproducible experiment runner, scenario generator, metrics collector, environment recorder, and CSV exporters (depends only on `simulation-core`).
- `simulation-tests`: JUnit 5 unit, integration, determinism, and strategy-equivalence tests.
- `visualizer`: Interactive LibGDX GUI (Simulation, Experiment, and Results screens).
- `benchmark-jmh`: JMH microbenchmarks for low-level data structures and traversal primitives.

## Prerequisites (macOS Apple Silicon)

Ensure `JAVA_HOME` points to a Java 25 arm64 JDK (e.g., Temurin 25):

```zsh
export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-25.jdk/Contents/Home
```

## Build & Test

```zsh
./gradlew build
./gradlew :simulation-tests:test
```

## Running Applications

- **Headless Benchmark CLI** (Phase 5):
  ```zsh
  ./gradlew :benchmark:run --args="--width 100 --height 100 --scenario LOW_ACTIVITY --material-occupancy-ratio 0.01 --distribution UNIFORM --strategies FULL_GRID,DIRTY_CELL,CHUNK_DIRTY --chunk-size 32 --seed 42 --warmup 100 --ticks 1000 --repetitions 3 --order ROTATING --output experiments/results"
  ```
- **Interactive LibGDX Visualizer** (Phase 7; macOS `-XstartOnFirstThread` is configured automatically in Gradle):
  ```zsh
  ./gradlew :visualizer:run
  ```

## Documentation

- [Architecture Overview](docs/ARCHITECTURE.md): Module dependencies, memory layout, core data flow, two-level chunk scheduling, metrics, and estimated primitive-array memory costs.
- [Simulation Semantics](docs/SIMULATION_SEMANTICS.md): Synchronous tick pipeline, material rules, conflict resolution, conservation and determinism guarantees, Dirty Cell sleep/wake-up rules, and Chunk + Dirty Cell equivalence requirements.
- [Benchmarking Guide](docs/BENCHMARKING.md): CLI configuration, scenarios/distributions, warm-up/restore semantics, timing and metric definitions, CSV schemas, environment metadata, and reproducibility limits.
- [CSV Schema V2](docs/CSV_SCHEMA_V2.md): Exact V2 column order, field definitions, NA rules, and experiment/run completion protocol.
- [Phase 6.1 Preflight](docs/BENCHMARKING.md): Pilot Schedule planning/replay, exact Snapshot archives, and formal Git/environment gates.
- [Phase 6.1 Preflight](docs/BENCHMARKING.md): Pilot matrix planning, Snapshot replay, formal Git gate, and replay/CSV validation instructions.

## Output Locations

- Experiment CSV results: `experiments/results/`
- Documentation: `docs/`
