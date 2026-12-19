const JOB_TYPES = [
  "SEND_EMAIL",
  "GENERATE_DOCUMENT",
  "GENERATE_PRESENTATION",
  "AI_CONTENT",
];

const JOB_TYPE_LABELS = {
  SEND_EMAIL: "Email Writing",
  GENERATE_DOCUMENT: "Document Writing",
  GENERATE_PRESENTATION: "Presentation Creation",
  AI_CONTENT: "AI Content",
};

const STATUS_COLORS = {
  QUEUED: "#EAB308",
  RUNNING: "#3985FF",
  COMPLETED: "#8050F5",
  FAILED: "#F58B24",
};

const TYPE_COLORS = ["#3985FF", "#25C878", "#F58B24", "#8050F5"];
export const TASK_OVERVIEW_RANGES = ["1h", "24h", "7d", "30d"];
const RANGE_MILLISECONDS = {
  "1h": 60 * 60 * 1000,
  "24h": 24 * 60 * 60 * 1000,
  "7d": 7 * 24 * 60 * 60 * 1000,
  "30d": 30 * 24 * 60 * 60 * 1000,
};

function validDate(value) {
  if (!value) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

function getDurationMs(job) {
  const startedAt = validDate(job.startedAt);
  const completedAt = validDate(job.completedAt);
  if (!startedAt || !completedAt) return null;
  const duration = completedAt.getTime() - startedAt.getTime();
  return duration >= 0 ? duration : null;
}

function dateKey(date) {
  return date.toISOString().slice(0, 10);
}

function relativeTime(date, now) {
  const elapsedMs = Math.max(0, now.getTime() - date.getTime());
  const minutes = Math.floor(elapsedMs / 60_000);
  if (minutes < 1) return "Just now";
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  if (days < 30) return `${days}d ago`;
  return date.toLocaleDateString();
}

function getJobTitle(job) {
  const type = String(job.type || "").toUpperCase();
  let payload = job.payload || {};
  if (typeof payload === "string") {
    try {
      payload = JSON.parse(payload);
    } catch {
      payload = {};
    }
  }
  return job.title || job.taskName || job.name || payload.title || payload.subject
    || JOB_TYPE_LABELS[type] || "Custom Task";
}

export function getTaskOverviewDistribution(jobs = [], range = "7d", now = new Date()) {
  const cutoff = now.getTime() - (RANGE_MILLISECONDS[range] || RANGE_MILLISECONDS["7d"]);
  const counts = { QUEUED: 0, RUNNING: 0, COMPLETED: 0, FAILED: 0 };

  for (const job of Array.isArray(jobs) ? jobs : []) {
    const createdAt = validDate(job.createdAt);
    const status = String(job.status || "").toUpperCase();
    if (createdAt && createdAt.getTime() >= cutoff && Object.hasOwn(counts, status)) {
      counts[status] += 1;
    }
  }

  return Object.entries(counts).map(([name, value]) => ({
    name,
    value,
    color: STATUS_COLORS[name],
  }));
}

export function getDashboardMetrics(jobs = [], now = new Date()) {
  const safeJobs = Array.isArray(jobs) ? jobs : [];
  const statusCounts = { QUEUED: 0, RUNNING: 0, COMPLETED: 0, FAILED: 0 };
  const typeCounts = Object.fromEntries(JOB_TYPES.map(type => [type, 0]));

  for (const job of safeJobs) {
    const status = String(job.status || "").toUpperCase();
    if (Object.hasOwn(statusCounts, status)) statusCounts[status] += 1;
    const type = String(job.type || "").toUpperCase();
    if (Object.hasOwn(typeCounts, type)) typeCounts[type] += 1;
  }

  const completedJobs = safeJobs.filter(job => String(job.status || "").toUpperCase() === "COMPLETED");
  const durations = completedJobs.map(getDurationMs).filter(duration => duration !== null);
  const terminalCount = statusCounts.COMPLETED + statusCounts.FAILED;
  const averageExecutionTimeMs = durations.length
    ? durations.reduce((sum, duration) => sum + duration, 0) / durations.length
    : null;

  const recentJobs = safeJobs
    .map((job, index) => ({ job, index, createdAt: validDate(job.createdAt) }))
    .filter(item => item.createdAt)
    .sort((a, b) => b.createdAt - a.createdAt || a.index - b.index)
    .slice(0, 5)
    .map(({ job, createdAt }) => ({
      id: job.id || job.jobId || `${job.type}-${createdAt.toISOString()}`,
      title: getJobTitle(job),
      status: String(job.status || "QUEUED").toUpperCase(),
      time: relativeTime(createdAt, now),
      type: String(job.type || "").toUpperCase(),
    }));

  const today = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate()));
  const firstDay = new Date(today);
  firstDay.setUTCDate(firstDay.getUTCDate() - 6);
  const trendByDay = new Map();
  for (const job of safeJobs) {
    const status = String(job.status || "").toUpperCase();
    if (status !== "COMPLETED" && status !== "FAILED") continue;
    const completedAt = validDate(job.completedAt);
    if (!completedAt || completedAt < firstDay || completedAt >= new Date(today.getTime() + 86_400_000)) continue;
    const key = dateKey(completedAt);
    const point = trendByDay.get(key) || { day: key, completed: 0, failed: 0 };
    if (status === "COMPLETED") point.completed += 1;
    if (status === "FAILED") point.failed += 1;
    trendByDay.set(key, point);
  }

  const executionData = completedJobs
    .map(job => ({ completedAt: validDate(job.completedAt), duration: getDurationMs(job) }))
    .filter(item => item.completedAt && item.duration !== null)
    .sort((a, b) => a.completedAt - b.completedAt)
    .map((item, index) => ({
      time: item.completedAt.toLocaleDateString(),
      value: item.duration / 1000,
      index: index + 1,
    }));

  return {
    totalJobs: safeJobs.length,
    ...statusCounts,
    successRate: terminalCount ? (statusCounts.COMPLETED / terminalCount) * 100 : 0,
    averageExecutionTimeMs,
    taskDistribution: Object.entries(statusCounts).map(([name, value]) => ({
      name,
      value,
      color: STATUS_COLORS[name],
    })),
    typeDistribution: JOB_TYPES.map((type, index) => ({
      name: JOB_TYPE_LABELS[type],
      value: typeCounts[type],
      color: TYPE_COLORS[index],
    })),
    performanceData: [...trendByDay.values()].sort((a, b) => a.day.localeCompare(b.day)),
    executionData,
    recentJobs,
  };
}

export function formatDuration(milliseconds) {
  return milliseconds === null || !Number.isFinite(milliseconds)
    ? "—"
    : `${(milliseconds / 1000).toFixed(1)} sec`;
}
