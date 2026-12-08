# Documentation Index

This index is the entry point for project documentation. Read the current user guides and technical specifications first; validation reports record what was actually checked. A phase label does not mean that phase passed its exit gate.

## Architecture

- [Architecture Overview](ARCHITECTURE.md) — technical specification for module dependencies, Core data flow, storage, chunk scheduling, benchmark boundaries, and optional diagnostics.

## Simulation Core

- [Simulation Semantics](SIMULATION_SEMANTICS.md) — normative specification for coordinates, tick ordering, material movement, deterministic conflicts, randomness, snapshots, state hashes, and metric interpretation.

## Update Strategies

- [Architecture Overview](ARCHITECTURE.md) — strategy implementation and scheduling structures.
- [Simulation Semantics](SIMULATION_SEMANTICS.md) — strategy-equivalence requirements, dirty-cell wake-up rules, and chunk-local candidate semantics.

## Visualizer

- [Visualizer Controls](VISUALIZER.md) — current run command, keyboard and mouse controls, clock behavior, snapshots, diagnostic overlays, and known limitations.
- [Phase 7.8 Audit](PHASE_7_8_AUDIT.md) — source-level findings for visualizer research readiness.
- [Phase 7.8 Validation](PHASE_7_8_VALIDATION.md) — test evidence and unmet exit criteria using PASS / FAIL / NOT TESTED / BLOCKED; do not treat untested items as passes.
- [Diagnostics overhead observations](../experiments/analysis/phase7-8-diagnostics-overhead.csv) — opt-in, non-formal raw OFF/ON measurements; not part of strategy experiments.

## Benchmark

- [Benchmarking Guide](BENCHMARKING.md) — CLI, workload generation, warm-up, measurement, ordering, Git provenance, and Pilot planning/replay/validation.
- [CSV Schema V2](CSV_SCHEMA_V2.md) — exact Run/Tick field order, definitions, missing-value rules, and lifecycle protocol.

## Experimental Protocol

- [Benchmarking Guide, Phase 6.1](BENCHMARKING.md#phase-61-pilot-preflight) — implemented formal Pilot defaults and schedule workflow.
- Phase 8 Tiny Pilot and formal experiment reports are not yet available. No Tiny Pilot or formal matrix has been run in this audit because the Phase 7.8 and clean-commit gates remain unmet.

## Development History

- [Project README](../README.md) — current overview and quick start.
- No separate historical phase reports were present in `docs/` at audit time. The current manuals preserve validated design details; audit and validation reports below track present readiness rather than rewriting history.
- [MVP Release Report](MVP_RELEASE_REPORT.md) — delivered scope, current verification results, one exploratory reproducibility check, and release limitations.

## Validation Reports

- [Documentation Audit](DOCUMENTATION_AUDIT.md) — inventory, status, code discrepancies, and documentation ownership.
- [Phase 7.8 Audit](PHASE_7_8_AUDIT.md) — repository and implementation findings.
- [Phase 7.8 Validation](PHASE_7_8_VALIDATION.md) — PASS / FAIL / NOT TESTED / BLOCKED status for exit criteria.
- [MVP Release Report](MVP_RELEASE_REPORT.md) — consolidated release handoff and release decision.