import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertTriangle, BarChart3, CalendarDays, ChartNoAxesCombined, Clock3,
  Download, FileChartColumn, FileDown, RefreshCw, Timer,
} from "lucide-react";
import { getScheduleRuns, listSchedules } from "../api/schedules";
import {
  buildReportCsv, buildReportPdf, downloadBlob, filterByReportRange,
  getReportRange, groupCount, summarizeJobs,
} from "../pages/reportUtils";

const RANGE_OPTIONS = [
  { id: "today", label: "Today" },
  { id: "7d", label: "Last 7 Days" },
  { id: "30d", label: "Last 30 Days" },
  { id: "custom", label: "Custom Range" },
];

function rangeTitle(filter, start, end) {
  if (filter === "custom") return `${start || "Start"} to ${end || "End"}`;
  return RANGE_OPTIONS.find(option => option.id === filter)?.label || "Last 7 Days";
}

function formatDate(value) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
}

function formatDuration(milliseconds) {
  if (!Number.isFinite(milliseconds) || milliseconds < 0) return "—";
  if (milliseconds < 1000) return `${Math.round(milliseconds)} ms`;
  if (milliseconds < 60_000) return `${(milliseconds / 1000).toFixed(1)} sec`;
  return `${(milliseconds / 60_000).toFixed(1)} min`;
}

function getDuration(job) {
  if (job.executionDurationMs !== null && job.executionDurationMs !== undefined && Number.isFinite(Number(job.executionDurationMs))) return Number(job.executionDurationMs);
  if (!job.startedAt || !job.completedAt) return null;
  const duration = new Date(job.completedAt).getTime() - new Date(job.startedAt).getTime();
  return Number.isFinite(duration) && duration >= 0 ? duration : null;
}

function StatCard({ icon: Icon, label, value, detail, color = "text-violet-300" }) {
  return (
    <article className="relative min-h-[130px] overflow-hidden rounded-2xl border border-[#303550] bg-gradient-to-br from-[#1E2239] via-[#1A1D32] to-[#171A2D] p-5 shadow-lg shadow-black/10">
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="text-sm font-medium text-slate-400">{label}</p>
          <p className="mt-3 text-3xl font-semibold tracking-tight text-[var(--rf-text-primary)]">{value}</p>
          {detail && <p className="mt-1 text-xs text-slate-500">{detail}</p>}
        </div>
        <Icon size={19} className={color} />
      </div>
    </article>
  );
}

function Panel({ title, description, icon: Icon, children, action }) {
  return (
    <section className="min-w-0 rounded-2xl border border-[#2D324E] bg-gradient-to-br from-[#191D32] to-[#15182B] p-5 shadow-lg shadow-black/10 lg:p-6">
      <div className="mb-5 flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="flex items-center gap-2 text-base font-semibold"><Icon size={17} className="text-violet-300" />{title}</h2>
          {description && <p className="mt-1 text-xs text-slate-500">{description}</p>}
        </div>
        {action}
      </div>
      {children}
    </section>
  );
}

function Empty({ children }) {
  return <p className="rounded-xl border border-dashed border-[#343957] px-4 py-8 text-center text-sm text-slate-500">{children}</p>;
}

function Counts({ items, emptyLabel }) {
  if (!items.length) return <Empty>{emptyLabel}</Empty>;
  return <div className="space-y-3">{items.map(({ label, count }) => <div key={label} className="flex items-center justify-between gap-3 text-sm"><span className="truncate text-slate-300">{label}</span><span className="rounded-lg border border-[#343957] bg-white/[0.025] px-2.5 py-1 text-xs font-semibold tabular-nums">{count}</span></div>)}</div>;
}

export default function Reports({ jobs, jobsLoading, jobsError, onRefresh }) {
  const [filter, setFilter] = useState("7d");
  const [customStart, setCustomStart] = useState("");
  const [customEnd, setCustomEnd] = useState("");
  const [schedules, setSchedules] = useState([]);
  const [runs, setRuns] = useState([]);
  const [loadingSchedules, setLoadingSchedules] = useState(true);
  const [scheduleError, setScheduleError] = useState("");

  const refreshSchedules = useCallback(async () => {
    setLoadingSchedules(true);
    setScheduleError("");
    try {
      const scheduleList = await listSchedules();
      const safeSchedules = Array.isArray(scheduleList) ? scheduleList : [];
      const histories = await Promise.all(safeSchedules.map(async schedule => {
        const firstPage = await getScheduleRuns(schedule.id, 0, 100);
        const content = Array.isArray(firstPage?.content) ? firstPage.content : [];
        const remainingPages = Array.from({ length: Math.max(0, (firstPage?.totalPages || 1) - 1) }, (_, index) => index + 1);
        const later = await Promise.all(remainingPages.map(page => getScheduleRuns(schedule.id, page, 100)));
        return [...content, ...later.flatMap(result => Array.isArray(result?.content) ? result.content : [])]
          .map(run => ({ ...run, scheduleName: schedule.name, taskType: schedule.taskType }));
      }));
      setSchedules(safeSchedules);
      setRuns(histories.flat());
    } catch (error) {
      setScheduleError(error.message || "Unable to load scheduler report data.");
      setSchedules([]);
      setRuns([]);
    } finally {
      setLoadingSchedules(false);
    }
  }, []);

  useEffect(() => {
    const loadId = window.setTimeout(() => refreshSchedules(), 0);
    return () => window.clearTimeout(loadId);
  }, [refreshSchedules]);

  const range = useMemo(() => getReportRange(filter, customStart, customEnd), [filter, customStart, customEnd]);
  const rangeLabel = rangeTitle(filter, customStart, customEnd);
  const filteredJobs = useMemo(() => filterByReportRange(jobs, range, job => job.createdAt), [jobs, range]);
  const filteredRuns = useMemo(() => filterByReportRange(runs, range, run => run.scheduledOccurrence), [runs, range]);
  const stats = useMemo(() => summarizeJobs(filteredJobs), [filteredJobs]);
  const types = useMemo(() => groupCount(filteredJobs, job => job.type), [filteredJobs]);
  const statuses = useMemo(() => groupCount(filteredJobs, job => job.status), [filteredJobs]);
  const durations = useMemo(() => {
    const values = filteredJobs.map(getDuration).filter(Number.isFinite);
    return { averageMs: values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : null, count: values.length };
  }, [filteredJobs]);
  const failures = useMemo(() => filteredJobs.filter(job => String(job.status).toUpperCase() === "FAILED"), [filteredJobs]);
  const scheduleStatuses = useMemo(() => groupCount(schedules, schedule => schedule.status), [schedules]);

  const customRangeInvalid = filter === "custom" && !range;
  const exportData = {
    rangeLabel, stats, jobs: filteredJobs, schedules, runs: filteredRuns, durations,
  };
  const pdfLines = useMemo(() => [
    "RUNFORGE - OPERATIONAL REPORT", `Date range: ${rangeLabel}`, "",
    "SUMMARY", `Total Jobs: ${stats.total}`, `Completed Jobs: ${stats.completed}`, `Failed Jobs: ${stats.failed}`, `Success Rate: ${stats.successRate.toFixed(1)}%`, "",
    "JOB EXECUTION REPORT", `Jobs in range: ${filteredJobs.length}`,
    ...filteredJobs.map(job => `${job.type || "Unknown"} | ${job.status || "Unknown"} | ${formatDate(job.createdAt)} | ${job.id}`), "",
    "PERFORMANCE REPORT", `Average execution duration: ${formatDuration(durations.averageMs)}`, `Jobs with duration: ${durations.count}`, `Success rate: ${stats.successRate.toFixed(1)}%`, "",
    "SCHEDULER REPORT", ...scheduleStatuses.map(item => `${item.label}: ${item.count}`),
    ...filteredRuns.map(run => `${run.scheduleName} | ${run.jobStatus || run.status} | ${formatDate(run.scheduledOccurrence)} | ${run.jobId || "No linked job"}`), "",
    "FAILURE ANALYSIS", ...failures.map(job => `${job.type || "Unknown"} | ${formatDate(job.createdAt)} | ${job.failureReason || "No failure reason supplied"}`),
  ], [rangeLabel, stats, filteredJobs, durations, scheduleStatuses, filteredRuns, failures]);

  const downloadCsv = () => downloadBlob(new Blob(["\uFEFF", buildReportCsv(exportData)], { type: "text/csv;charset=utf-8" }), "runforge-report.csv");
  const downloadPdf = () => downloadBlob(buildReportPdf(pdfLines), "runforge-report.pdf");

  const hasDataError = jobsError || scheduleError;
  const busy = jobsLoading || loadingSchedules;

  return (
    <div className="space-y-6">
      <header className="flex flex-col justify-between gap-5 xl:flex-row xl:items-end">
        <div>
          <p className="flex items-center gap-2 text-xs font-semibold uppercase tracking-[0.18em] text-violet-400"><FileChartColumn size={15} />Analytics workspace</p>
          <h1 className="mt-2 text-3xl font-bold tracking-tight sm:text-4xl">Reports</h1>
          <p className="mt-2 max-w-2xl text-sm text-slate-400">Job execution, performance, scheduler activity, and failure insights from your RunForge data.</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button type="button" onClick={() => { onRefresh(); refreshSchedules(); }} disabled={busy} className="inline-flex items-center gap-2 rounded-xl border border-[#343957] px-3.5 py-2.5 text-xs font-semibold text-slate-300 transition hover:bg-white/[0.04] disabled:opacity-50"><RefreshCw size={14} className={busy ? "animate-spin" : ""}/>Refresh</button>
          <button type="button" onClick={downloadCsv} disabled={customRangeInvalid} className="inline-flex items-center gap-2 rounded-xl border border-[#343957] px-3.5 py-2.5 text-xs font-semibold text-slate-300 transition hover:bg-white/[0.04] disabled:opacity-50"><Download size={14}/>Export CSV</button>
          <button type="button" onClick={downloadPdf} disabled={customRangeInvalid} className="inline-flex items-center gap-2 rounded-xl bg-violet-600 px-3.5 py-2.5 text-xs font-semibold text-white transition hover:bg-violet-500 disabled:opacity-50"><FileDown size={14}/>Download PDF</button>
        </div>
      </header>

      <section className="flex flex-col gap-4 rounded-2xl border border-[#292D49] bg-[#191D32] p-4 sm:flex-row sm:items-center sm:justify-between sm:p-5">
        <div className="flex items-center gap-2 text-sm font-semibold"><CalendarDays size={17} className="text-violet-300"/>Report date range</div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="flex flex-wrap gap-1 rounded-xl border border-[#303550] bg-[#0D1120] p-1">
            {RANGE_OPTIONS.map(option => <button key={option.id} type="button" onClick={() => setFilter(option.id)} aria-pressed={filter === option.id} className={`rounded-lg px-3 py-2 text-xs font-medium transition ${filter === option.id ? "bg-violet-600 text-white" : "text-slate-400 hover:text-white"}`}>{option.label}</button>)}
          </div>
          {filter === "custom" && <div className="flex items-center gap-2"><input aria-label="Report start date" type="date" value={customStart} onChange={event => setCustomStart(event.target.value)} className="rounded-lg border border-[#343957] bg-[#0D1120] px-2.5 py-2 text-xs"/><span className="text-xs text-slate-500">to</span><input aria-label="Report end date" type="date" value={customEnd} onChange={event => setCustomEnd(event.target.value)} className="rounded-lg border border-[#343957] bg-[#0D1120] px-2.5 py-2 text-xs"/></div>}
        </div>
      </section>
      {customRangeInvalid && <p role="alert" className="text-sm text-amber-400">Choose a valid custom date range with a start and end date.</p>}
      {hasDataError && <div role="alert" className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-500/20 bg-red-500/10 p-4 text-sm text-red-300"><span>{jobsError || scheduleError}</span><button onClick={() => { onRefresh(); refreshSchedules(); }} className="font-semibold underline">Retry</button></div>}

      <section className="grid grid-cols-1 gap-4 min-[520px]:grid-cols-2 2xl:grid-cols-4">
        <StatCard icon={BarChart3} label="Total Jobs" value={busy && jobs.length === 0 ? "…" : stats.total} detail={rangeLabel}/>
        <StatCard icon={ChartNoAxesCombined} label="Completed Jobs" value={stats.completed} color="text-emerald-400" detail={`${stats.queued} queued · ${stats.running} running`}/>
        <StatCard icon={AlertTriangle} label="Failed Jobs" value={stats.failed} color="text-red-400" detail="In selected date range"/>
        <StatCard icon={Timer} label="Success Rate" value={`${stats.successRate.toFixed(1)}%`} detail="Completed / completed + failed"/>
      </section>

      {busy && <div className="rounded-xl border border-[#292D49] bg-[#191D32] p-4 text-sm text-slate-400">Loading scheduler report data…</div>}

      <section className="grid grid-cols-1 gap-4 xl:grid-cols-2">
        <Panel title="Job Execution Report" description="Job types and statuses based on job creation time." icon={BarChart3}>
          <div className="grid gap-6 sm:grid-cols-2">
            <div><p className="mb-3 text-xs font-semibold uppercase tracking-wide text-slate-500">Job types</p><Counts items={types} emptyLabel="No jobs in this date range."/></div>
            <div><p className="mb-3 text-xs font-semibold uppercase tracking-wide text-slate-500">Statuses</p><Counts items={statuses} emptyLabel="No job statuses to report."/></div>
          </div>
          <div className="mt-5 overflow-x-auto rounded-xl border border-[#292D49]"><table className="w-full min-w-[720px] text-left text-xs"><thead className="bg-[#121629] text-[10px] uppercase tracking-wide text-slate-500"><tr><th className="px-3 py-2.5">Type</th><th className="px-3 py-2.5">Status</th><th className="px-3 py-2.5">Created</th><th className="px-3 py-2.5">Duration</th><th className="px-3 py-2.5">Job ID</th></tr></thead><tbody>{filteredJobs.map(job => <tr key={job.id} className="border-t border-[#292D49]"><td className="px-3 py-2.5 text-slate-300">{job.type || "Unknown"}</td><td className="px-3 py-2.5">{job.status || "Unknown"}</td><td className="px-3 py-2.5 text-slate-400">{formatDate(job.createdAt)}</td><td className="px-3 py-2.5 text-slate-400">{formatDuration(getDuration(job))}</td><td className="max-w-44 truncate px-3 py-2.5 font-mono text-[10px] text-slate-500">{job.id}</td></tr>)}</tbody></table>{!filteredJobs.length && <p className="p-4 text-center text-xs text-slate-500">No job executions in this date range.</p>}</div>
        </Panel>

        <Panel title="Performance Report" description="Execution duration and completed-job success rate." icon={Timer}>
          <div className="grid grid-cols-2 gap-3">
            <div className="rounded-xl border border-[#292D49] bg-[#0D1120] p-4"><p className="text-xs text-slate-500">Average duration</p><p className="mt-2 text-2xl font-semibold text-[var(--rf-text-primary)]">{formatDuration(durations.averageMs)}</p></div>
            <div className="rounded-xl border border-[#292D49] bg-[#0D1120] p-4"><p className="text-xs text-slate-500">Measured jobs</p><p className="mt-2 text-2xl font-semibold text-[var(--rf-text-primary)]">{durations.count}</p></div>
          </div>
          <p className="mt-4 text-sm text-slate-400">Success rate: <span className="font-semibold text-emerald-400">{stats.successRate.toFixed(1)}%</span></p>
          <p className="mt-2 text-xs leading-5 text-slate-500">Duration uses the API's executionDurationMs when present, otherwise the difference between startedAt and completedAt. Jobs without timing data are omitted from the average.</p>
        </Panel>

        <Panel title="Scheduler Report" description="Current schedule status and occurrences in the selected date range." icon={CalendarDays}>
          <div className="mb-5 flex flex-wrap gap-2">{scheduleStatuses.map(item => <span key={item.label} className="rounded-full border border-[#343957] bg-white/[0.025] px-3 py-1.5 text-xs text-slate-300">{item.label}: <strong className="text-[var(--rf-text-primary)]">{item.count}</strong></span>)}</div>
          {filteredRuns.length ? <div className="space-y-2">{filteredRuns.map(run => <article key={run.id} className="grid gap-2 rounded-xl border border-[#292D49] bg-[#0D1120] p-3 sm:grid-cols-[1fr_auto] sm:items-center"><div className="min-w-0"><p className="truncate text-sm font-medium text-slate-200">{run.scheduleName}</p><p className="mt-1 text-xs text-slate-500">{run.taskType} · {formatDate(run.scheduledOccurrence)}</p></div><span className="justify-self-start rounded-full border border-[#343957] px-2.5 py-1 text-[10px] font-semibold text-slate-300 sm:justify-self-end">{run.jobStatus || run.status || "Unknown"}</span></article>)}</div> : <Empty>{loadingSchedules ? "Loading execution history…" : "No scheduler executions in this date range."}</Empty>}
        </Panel>

        <Panel title="Failure Analysis" description="Failed jobs and failure details returned by the jobs API." icon={AlertTriangle}>
          {!failures.length ? <Empty>{filteredJobs.length ? "No failed jobs in this date range." : "No jobs in this date range."}</Empty> : <div className="space-y-2">{failures.map(job => <article key={job.id} className="rounded-xl border border-red-500/15 bg-red-500/[0.035] p-3"><div className="flex flex-wrap items-center justify-between gap-2"><p className="text-sm font-medium text-slate-200">{job.type || "Unknown task"}</p><time className="text-xs text-slate-500">{formatDate(job.createdAt)}</time></div><p className="mt-2 whitespace-pre-wrap break-words text-xs leading-5 text-red-300">{job.failureReason || "No failure reason was supplied by the backend."}</p><p className="mt-2 truncate font-mono text-[10px] text-slate-500">{job.id}</p></article>)}</div>}
        </Panel>
      </section>
      <p className="flex items-center justify-center gap-2 py-1 text-[11px] text-slate-600"><Clock3 size={13}/>Job date filters use createdAt; scheduler history filters use scheduledOccurrence.</p>
    </div>
  );
}
