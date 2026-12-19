import test from "node:test";
import assert from "node:assert/strict";
import { formatDuration, getDashboardMetrics, getTaskOverviewDistribution, TASK_OVERVIEW_RANGES } from "./dashboardMetrics.js";
import { navigateToJobsTab } from "./dashboardInteractions.js";

const now = new Date("2026-12-18T12:00:00.000Z");

test("empty history returns zero counts and empty chart and recent data", () => {
  const metrics = getDashboardMetrics([], now);
  assert.equal(metrics.totalJobs, 0);
  assert.equal(metrics.successRate, 0);
  assert.equal(metrics.averageExecutionTimeMs, null);
  assert.deepEqual(metrics.taskDistribution.map(({ value }) => value), [0, 0, 0, 0]);
  assert.equal(metrics.typeDistribution.length, 4);
  assert.deepEqual(metrics.performanceData, []);
  assert.deepEqual(metrics.executionData, []);
  assert.deepEqual(metrics.recentJobs, []);
  assert.equal(formatDuration(null), "—");
});

test("counts all four statuses and calculates success rate from terminal jobs only", () => {
  const jobs = [
    { status: "COMPLETED", type: "SEND_EMAIL" },
    { status: "COMPLETED", type: "AI_CONTENT" },
    { status: "FAILED", type: "GENERATE_DOCUMENT" },
    { status: "RUNNING", type: "GENERATE_PRESENTATION" },
    { status: "QUEUED", type: "AI_CONTENT" },
  ];
  const metrics = getDashboardMetrics(jobs, now);
  assert.equal(metrics.totalJobs, 5);
  assert.deepEqual([metrics.QUEUED, metrics.RUNNING, metrics.COMPLETED, metrics.FAILED], [1, 1, 2, 1]);
  assert.equal(metrics.successRate, (2 / 3) * 100);
});

test("average execution time uses completed jobs with valid timestamps only", () => {
  const jobs = [
    { status: "COMPLETED", startedAt: "2026-12-18T10:00:00Z", completedAt: "2026-12-18T10:00:10Z" },
    { status: "COMPLETED", startedAt: "2026-12-18T10:00:00Z", completedAt: "2026-12-18T10:00:30Z" },
    { status: "FAILED", startedAt: "2026-12-18T10:00:00Z", completedAt: "2026-12-18T10:02:00Z" },
    { status: "RUNNING", startedAt: "2026-12-18T10:00:00Z" },
    { status: "COMPLETED", startedAt: "invalid", completedAt: "2026-12-18T10:00:30Z" },
    { status: "COMPLETED", startedAt: "2026-12-18T10:01:00Z", completedAt: "2026-12-18T10:00:30Z" },
  ];
  const metrics = getDashboardMetrics(jobs, now);
  assert.equal(metrics.averageExecutionTimeMs, 20_000);
  assert.equal(metrics.executionData.length, 2);
  assert.equal(formatDuration(metrics.averageExecutionTimeMs), "20.0 sec");
});

test("performance trend groups terminal jobs by completion date in chronological order", () => {
  const jobs = [
    { status: "FAILED", completedAt: "2026-12-18T10:00:00Z" },
    { status: "COMPLETED", completedAt: "2026-12-16T10:00:00Z" },
    { status: "COMPLETED", completedAt: "2026-12-18T11:00:00Z" },
    { status: "RUNNING", completedAt: "2026-12-17T10:00:00Z" },
    { status: "FAILED", completedAt: "invalid" },
  ];
  assert.deepEqual(getDashboardMetrics(jobs, now).performanceData, [
    { day: "2026-12-16", completed: 1, failed: 0 },
    { day: "2026-12-18", completed: 1, failed: 1 },
  ]);
});

test("job type distribution includes every supported category and zero counts", () => {
  const metrics = getDashboardMetrics([
    { type: "SEND_EMAIL" },
    { type: "AI_CONTENT" },
    { type: "AI_CONTENT" },
    { type: "UNKNOWN" },
  ], now);
  assert.deepEqual(metrics.typeDistribution.map(({ value }) => value), [1, 0, 0, 2]);
});

test("recent jobs are ordered by persisted creation time and use readable type fallback", () => {
  const metrics = getDashboardMetrics([
    { id: "old", type: "SEND_EMAIL", status: "COMPLETED", createdAt: "2026-12-17T12:00:00Z" },
    { id: "new", type: "AI_CONTENT", status: "QUEUED", createdAt: "2026-12-18T11:30:00Z", payload: { title: "Refined copy" } },
    { id: "bad-date", type: "AI_CONTENT", createdAt: "not a date" },
  ], now);
  assert.deepEqual(metrics.recentJobs.map(({ id }) => id), ["new", "old"]);
  assert.equal(metrics.recentJobs[0].title, "Refined copy");
  assert.equal(metrics.recentJobs[0].time, "30m ago");
  assert.equal(metrics.recentJobs[1].title, "Email Writing");
});

test("Task Overview range selections update the persisted status distribution", () => {
  const jobs = [
    { status: "COMPLETED", createdAt: "2026-12-18T11:30:00Z" },
    { status: "FAILED", createdAt: "2026-12-18T10:30:00Z" },
    { status: "RUNNING", createdAt: "2026-12-17T12:00:00Z" },
    { status: "QUEUED", createdAt: "2026-12-01T12:00:00Z" },
  ];

  assert.deepEqual(TASK_OVERVIEW_RANGES, ["1h", "24h", "7d", "30d"]);
  assert.deepEqual(getTaskOverviewDistribution(jobs, "1h", now).map(({ value }) => value), [0, 0, 1, 0]);
  assert.deepEqual(getTaskOverviewDistribution(jobs, "7d", now).map(({ value }) => value), [0, 1, 1, 1]);
  assert.deepEqual(getTaskOverviewDistribution(jobs, "30d", now).map(({ value }) => value), [1, 1, 1, 1]);
});

test("Recent Tasks View All navigation opens the Jobs tab", () => {
  let activeTab = "Metrics";
  navigateToJobsTab(tab => { activeTab = tab; });
  assert.equal(activeTab, "Jobs");
});
