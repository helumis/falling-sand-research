package com.fallingsand.benchmark.runner;

import com.fallingsand.benchmark.result.BenchmarkRunResult;
import com.fallingsand.core.strategy.StrategyType;

import java.io.IOException;

/** Receives one run at a time so production callers can persist and release Tick arrays immediately. */
public interface BenchmarkRunListener {
    void onRunStarted(String runId, int repetition, int executionOrderIndex, StrategyType strategy)
            throws IOException;

    void onRunCompleted(BenchmarkRunResult result) throws IOException;
}
