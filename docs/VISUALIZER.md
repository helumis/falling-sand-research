# Interactive Visualizer (Phase 7.5-7.7)

The visualizer is a headless-core consumer built with LibGDX and LWJGL3. It reads and edits grid state only through `SimulationEngine` public APIs; it never accesses `SimulationGrid` internals or update-strategy private buffers.

## Run

```zsh
./gradlew :visualizer:run
```

On macOS, the Gradle task adds `-XstartOnFirstThread`. Use the `--smoke-test` argument for a headless startup check:

```zsh
./gradlew :visualizer:run --args="--smoke-test"
```

Smoke mode opens no interactive window. It initializes the LibGDX/LWJGL backend, reports runtime versions and GL availability, then exits.

In VS Code on macOS, select **Falling Sand Visualizer** in Run and Debug and press F5. The launch profile uses `projectName: visualizer`, runs the root-level `Build Visualizer (Gradle Wrapper)` prelaunch task (`./gradlew :visualizer:classes --no-daemon`), enables native access, and sets `-XstartOnFirstThread`. **Falling Sand Visualizer Smoke Test** uses the same Debugger setup with `--smoke-test`; its native window is hidden and exits after reporting the GL/runtime versions. The task working directory is the repository root, where `gradlew` is present.

## Controls

- Left mouse: paint the selected material.
- Right mouse: erase to `AIR`.
- Middle mouse drag: pan the camera.
- Mouse wheel: zoom around the pointer.
- Left/right mouse drag: paint continuously along the motion path using Bresenham interpolation.
- `1`: AIR brush.
- `2`: WALL brush.
- `3`: SAND brush.
- `4`: WATER brush.
- `Space`: pause or resume simulation ticks.
- `N`: advance exactly one Tick.
- `R`: clear the grid and reset Tick Count to zero.
- `E`: reset and randomize with 18% SAND and 12% WATER.
- `F1`: Full Grid strategy.
- `F2`: Dirty Cell strategy.
- `F3`: Chunk + Dirty Cell strategy with chunk size 32.
- `-`: decrease simulation speed.
- `=`: increase simulation speed.


## Rendering

The simulation is represented by a 160 × 90 core grid. Grid cells are uploaded into one 160 × 90 `Pixmap` and then one `Texture`; no Java object is allocated per Grid Cell. Rendering uses a nearest-neighbor texture draw scaled into the left-hand simulation area.

LibGDX rendering is outside `SimulationEngine.step()` timing. The overlay uses the returned `TickMetrics` for `tickTimeNs`, candidate count and successful-move count. FPS comes from `Gdx.graphics.getFramesPerSecond()`.

## Performance Controls

Simulation speed is a Tick accumulator with preset requested rates of 1, 5, 15, 30, 60 and 120 Ticks/s. `FPS` is the render-frame rate; `Speed` is the configured simulation rate, not a measured actual TPS. The accumulator resets when speed or pause state changes. At most 20 simulation steps run in one frame; when the cap is reached, remaining accumulated time is discarded.

## Phase 7.5 Controls

- `[` / `]`: decrease/increase brush radius.
- `B`: toggle Circle/Square brush.
- `C`: show/hide current Grid coordinate.
- Window resize: the viewport recalculates width/height; Grid state and Tick Count are unchanged, while pan and zoom reset to the default view.

Fast mouse drag painting uses Bresenham interpolation and is independent of Mouse Event frequency. Brush shape/radius operate in Y-up Grid coordinates. View zoom/pan are applied to the screen-to-world-to-grid mapping and never modify the Core Grid coordinates.

## Phase 7.6 Snapshots

- `S`: choose a `.fssnap` file and save the current Grid, Tick Count and Seed.
- `L`: choose an archive and atomically validate/restore it.
- Failed load leaves the currently running Grid state unchanged.
- Restored state records the archive Tick Count and Seed. `Initial Hash` and `Current Hash` are displayed separately.

The UI uses `SnapshotArchive.writeNew()` / `read()` and `SimulationEngine.restore(snapshot, seed, tickCount)`. Archive reads/writes and restore are dispatched to the LibGDX application thread after the Swing file chooser returns, preventing concurrent Core access from the chooser thread. Snapshot I/O is outside strategy `tickTimeNs`, but synchronous file I/O can pause rendering. Fixed-seed replay from the same restored snapshot is supported; arbitrary UI event-history replay is not implemented.

## Phase 7.7 Diagnostics

- `D`: enable/disable optional coordinate diagnostics.
- `J`: candidate cells.
- `X`: active/evaluated cells.
- `V`: wake-up cells.
- `K`: successful move destinations.
- `Z`: active chunks.
- `H`: processed chunks.

The Core exposes `DiagnosticCollector`, `PrimitiveDiagnosticCollector`, and detached `DiagnosticSnapshot` data only through an explicit Engine switch. It records candidate/active/wakeup/move/chunk coordinates from strategy callbacks. Diagnostic callbacks add work inside the measured strategy step when enabled and must not change the Grid or strategy result. Benchmark paths leave diagnostics disabled. Snapshot arrays are copied after each collected tick and are mutable to callers; treat them as read-only.

Diagnostic overlay colors are:

- Candidate: red.
- Active: cyan.
- Wake-up: yellow.
- Moves: green.
- Processed chunks: orange outlines.
- Active chunks: green outlines.
- Grid chunk boundaries: low-opacity white.

## Public Core API Boundary

Visualizer editing uses `SimulationEngine.setCell()`; clearing uses `SimulationEngine.clear()`; strategy changes use `SimulationEngine.setStrategy()`; snapshots/restores remain available through `SimulationEngine.snapshot()` and `restore()`. `VisualizerController` does not use private Core fields, and no core strategy, material rule or randomness implementation is modified.

## Demo Walkthrough

1. Start the visible app with VS Code Run and Debug profile **Falling Sand Visualizer** (F5), or use `./gradlew :visualizer:run` from the repository root.
2. Select SAND with `3`, WATER with `4`, or WALL with `2`; paint with the left mouse button and erase with the right. Drag to draw a continuous stroke. Use `B` and `[` / `]` to demonstrate brush shape and radius.
3. Use `Space` to pause/resume and `N` for one Tick. Use `R` to clear or `E` to randomize.
4. Compare strategies with `F1` Full Grid, `F2` Dirty Cell, and `F3` Chunk + Dirty Cell (chunk size 32). Strategy selection reinitializes tracking without intentionally editing the Grid.
5. Pan with the middle button, zoom with the wheel, and use `C` to show the Grid coordinate under the pointer. Resize the window; the Grid stays 160 × 90 and camera pan/zoom reset.
6. Press `D`, then `J`, `X`, `V`, `K`, `Z`, and `H` to inspect diagnostic coordinate overlays. Diagnostics are opt-in and add work inside the measured strategy step while enabled.
7. Press `S` to save a `.fssnap`, continue or edit the scene, then press `L` and load the saved state. Compare the displayed initial/current hashes and restored Tick Count.

The steps describe the current controls; they are not a claim that every visible interaction has passed manual acceptance. See [Phase 7.8 Validation](PHASE_7_8_VALIDATION.md) for the actual test status.

## Known Limitations

- The interactive Grid is fixed at 160 × 90; resize changes the viewport, not Grid dimensions. Resize resets camera pan and zoom.
- Focus loss does not automatically pause the simulation. A long frame is capped at 20 Ticks and excess accumulated time is dropped; manually verify this behavior on the target desktop environment.
- The UI displays requested Ticks/s, not a measured actual TPS value.
- Archive I/O is synchronous on the LibGDX application thread and may briefly stall rendering.
- The hidden native GL context smoke passed, but visible-window interaction, focus loss, and long-duration behavior were not part of that smoke; see [Phase 7.8 Validation](PHASE_7_8_VALIDATION.md).
