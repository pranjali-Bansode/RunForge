function startOfLocalDay(date) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}

function addLocalDays(date, days) {
  const result = new Date(date);
  result.setDate(result.getDate() + days);
  return result;
}

export function getReportRange(filter, customStart = "", customEnd = "", now = new Date()) {
  const today = startOfLocalDay(now);
  if (filter === "today") return { start: today, end: addLocalDays(today, 1) };
  if (filter === "7d") return { start: addLocalDays(today, -6), end: addLocalDays(today, 1) };
  if (filter === "30d") return { start: addLocalDays(today, -29), end: addLocalDays(today, 1) };
  if (filter !== "custom" || !customStart || !customEnd) return null;

  const start = new Date(`${customStart}T00:00:00`);
  const end = new Date(`${customEnd}T00:00:00`);
  if (!Number.isFinite(start.getTime()) || !Number.isFinite(end.getTime()) || start > end) return null;
  return { start, end: addLocalDays(end, 1) };
}

export function filterByReportRange(items, range, getTimestamp) {
  if (!range) return [];
  return (Array.isArray(items) ? items : []).filter(item => {
    const timestamp = getTimestamp(item);
    if (!timestamp) return false;
    const date = new Date(timestamp);
    return Number.isFinite(date.getTime()) && date >= range.start && date < range.end;
  });
}

export function summarizeJobs(jobs) {
  const counts = { COMPLETED: 0, FAILED: 0, QUEUED: 0, RUNNING: 0 };
  for (const job of jobs) {
    const status = String(job.status || "UNKNOWN").toUpperCase();
    counts[status] = (counts[status] || 0) + 1;
  }
  const terminalCount = counts.COMPLETED + counts.FAILED;
  return {
    total: jobs.length,
    completed: counts.COMPLETED,
    failed: counts.FAILED,
    queued: counts.QUEUED,
    running: counts.RUNNING,
    successRate: terminalCount ? (counts.COMPLETED / terminalCount) * 100 : 0,
    byStatus: counts,
  };
}

export function groupCount(items, getLabel) {
  const counts = new Map();
  for (const item of items) {
    const label = getLabel(item) || "Unknown";
    counts.set(label, (counts.get(label) || 0) + 1);
  }
  return [...counts.entries()].map(([label, count]) => ({ label, count })).sort((a, b) => a.label.localeCompare(b.label));
}

function csvCell(value) {
  const text = value == null ? "" : String(value);
  return `"${text.replaceAll('"', '""')}"`;
}

export function buildReportCsv({ rangeLabel, stats, jobs, schedules, runs, durations }) {
  const rows = [
    ["RunForge Report", rangeLabel],
    [],
    ["Statistics", "Value"],
    ["Total Jobs", stats.total], ["Completed Jobs", stats.completed], ["Failed Jobs", stats.failed], ["Success Rate", `${stats.successRate.toFixed(1)}%`],
    [], ["Job Execution History"], ["Job ID", "Type", "Status", "Created At", "Started At", "Completed At", "Execution Duration (ms)", "Failure Reason"],
    ...jobs.map(job => [job.id, job.type, job.status, job.createdAt, job.startedAt, job.completedAt, job.executionDurationMs, job.failureReason]),
    [], ["Scheduler Status"], ["Schedule", "Task Type", "Status", "Next Run", "Last Run"],
    ...schedules.map(schedule => [schedule.name, schedule.taskType, schedule.status, schedule.nextRunAt, schedule.lastRunAt]),
    [], ["Scheduler Execution History"], ["Schedule", "Occurrence", "Enqueued At", "Job ID", "Job Status", "Run Status", "Error"],
    ...runs.map(run => [run.scheduleName, run.scheduledOccurrence, run.enqueuedAt, run.jobId, run.jobStatus, run.status, run.errorReason]),
    [], ["Performance Durations"], ["Average Execution Duration (ms)", durations.averageMs ?? ""], ["Jobs With Duration", durations.count],
  ];
  return rows.map(row => row.map(csvCell).join(",")).join("\r\n");
}

function pdfText(value) {
  return String(value ?? "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/[^\x20-\x7E]/g, "?").replaceAll("\\", "\\\\").replaceAll("(", "\\(").replaceAll(")", "\\)");
}

export function buildReportPdf(lines) {
  const chunks = [];
  for (let index = 0; index < lines.length; index += 52) chunks.push(lines.slice(index, index + 52));
  if (!chunks.length) chunks.push(["RunForge Report"]);
  const objects = [];
  const pageIds = chunks.map((_, index) => 4 + index * 2);
  objects[1] = "<< /Type /Catalog /Pages 2 0 R >>";
  objects[2] = `<< /Type /Pages /Kids [${pageIds.map(id => `${id} 0 R`).join(" ")}] /Count ${pageIds.length} >>`;
  objects[3] = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>";

  chunks.forEach((pageLines, index) => {
    const pageId = pageIds[index];
    const streamId = pageId + 1;
    const content = ["BT", "/F1 10 Tf", "50 790 Td", "13 TL", ...pageLines.map((line, lineIndex) => `${lineIndex ? "T* " : ""}(${pdfText(line)}) Tj`), "ET"].join("\n");
    objects[pageId] = `<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 842] /Resources << /Font << /F1 3 0 R >> >> /Contents ${streamId} 0 R >>`;
    objects[streamId] = `<< /Length ${content.length} >>\nstream\n${content}\nendstream`;
  });

  let document = "%PDF-1.4\n";
  const offsets = [0];
  for (let id = 1; id < objects.length; id += 1) {
    offsets[id] = document.length;
    document += `${id} 0 obj\n${objects[id]}\nendobj\n`;
  }
  const xrefOffset = document.length;
  document += `xref\n0 ${objects.length}\n0000000000 65535 f \n`;
  for (let id = 1; id < objects.length; id += 1) document += `${String(offsets[id]).padStart(10, "0")} 00000 n \n`;
  document += `trailer\n<< /Size ${objects.length} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF`;
  return new Blob([document], { type: "application/pdf" });
}

export function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  link.click();
  URL.revokeObjectURL(url);
}
