package com.fallingsand.benchmark.result;

import com.fallingsand.benchmark.metrics.BenchmarkMetrics;

/** A completed strategy run with its primitive tick samples and aggregate summary. */
public record BenchmarkRunResult(BenchmarkSummary summary, BenchmarkMetrics metrics) {
}
