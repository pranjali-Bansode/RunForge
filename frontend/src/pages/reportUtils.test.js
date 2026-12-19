import assert from "node:assert/strict";
import test from "node:test";
import { buildReportCsv, buildReportPdf, filterByReportRange, getReportRange, summarizeJobs } from "./reportUtils.js";

test("report ranges include the selected local calendar dates", () => {
  const now = new Date(2026, 5, 15, 17, 30);
  const today = getReportRange("today", "", "", now);
  assert.equal(today.start.getDate(), 15);
  assert.equal(today.end.getDate(), 16);
  const sevenDays = getReportRange("7d", "", "", now);
  assert.equal(sevenDays.start.getDate(), 9);
  assert.equal(sevenDays.end.getDate(), 16);
  const thirtyDays = getReportRange("30d", "", "", now);
  assert.equal(thirtyDays.start.getDate(), 17);
  assert.equal(thirtyDays.start.getMonth(), 4);
});

test("custom ranges are inclusive of the end date and reject invalid ordering", () => {
  const range = getReportRange("custom", "2026-06-10", "2026-06-12", new Date(2026, 5, 15));
  const included = filterByReportRange([
    { createdAt: "2026-06-10T01:00:00" },
    { createdAt: "2026-06-12T22:00:00" },
    { createdAt: "2026-06-13T00:00:00" },
  ], range, item => item.createdAt);
  assert.equal(included.length, 2);
  assert.equal(getReportRange("custom", "2026-06-13", "2026-06-12"), null);
});

test("report totals and success rate are calculated from filtered jobs", () => {
  const stats = summarizeJobs([
    { status: "COMPLETED" }, { status: "FAILED" }, { status: "QUEUED" }, { status: "COMPLETED" },
  ]);
  assert.deepEqual({ total: stats.total, completed: stats.completed, failed: stats.failed, successRate: stats.successRate }, {
    total: 4, completed: 2, failed: 1, successRate: 66.66666666666666,
  });
});

test("CSV and PDF exports contain report details and valid download formats", async () => {
  const data = {
    rangeLabel: "Today", stats: { total: 1, completed: 1, failed: 0, successRate: 100 },
    jobs: [{ id: "job-1", type: "AI_CONTENT", status: "COMPLETED", failureReason: "" }],
    schedules: [], runs: [], durations: { averageMs: 1200, count: 1 },
  };
  const csv = buildReportCsv(data);
  assert.match(csv, /AI_CONTENT/);
  assert.match(csv, /100\.0%/);
  const pdf = buildReportPdf(["RUNFORGE REPORT", "Total Jobs: 1"]);
  assert.equal(pdf.type, "application/pdf");
  assert.match(await pdf.text(), /^%PDF-1\.4/);
  assert.match(await pdf.text(), /%%EOF$/);
});
