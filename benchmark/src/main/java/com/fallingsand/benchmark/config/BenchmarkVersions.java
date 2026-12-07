package com.fallingsand.benchmark.config;

/** Explicit identifiers for benchmark data and deterministic generation semantics. */
public final class BenchmarkVersions {
    public static final int CSV_SCHEMA_VERSION = 2;
    public static final String GENERATOR_VERSION = "initial-state-generator-v1";
    public static final String SIMULATION_SEMANTICS_VERSION = "falling-sand-semantics-v1";

    private BenchmarkVersions() {
    }
}
