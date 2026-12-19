
import { useState, useEffect, useCallback } from "react";
import EmailTaskForm from "../components/EmailTaskForm";
import Jobs from "../components/Jobs";
import DashboardNavbar from "../components/DashboardNavbar";
import TaskSelector from "../components/TaskSelector";
import DocumentTaskForm from "../components/DocumentTaskForm";
import PresentationTaskForm from "../components/PresentationTaskForm";
import AiContentTaskForm from "../components/AiContentTaskForm";
import Schedulers from "../components/Schedulers";
import ThemeSettings from "../components/ThemeSettings";
import Reports from "../components/Reports";
import { listJobs } from "../api/jobs";

import {
  Activity,
  ArrowRight,
  BarChart3,
  BriefcaseBusiness,
  CheckCircle2,
  ChevronDown,
  CircleAlert,
  FileText,
  Home,
  Laptop,
  FileChartColumn,
  Presentation,
  Rocket,
  Settings,
  Sparkles,
  Timer,
  UserRound,
  Plus,
} from "lucide-react";
import { formatDuration, getDashboardMetrics, getTaskOverviewDistribution, TASK_OVERVIEW_RANGES } from "./dashboardMetrics";
import { navigateToJobsTab } from "./dashboardInteractions";

import {
  Area,
  AreaChart,
  CartesianGrid,
  Cell,
  Line,
  LineChart,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";

// Backend API
const API_URL = "http://localhost:8081/api/jobs";

const TYPE_ICONS = {
  SEND_EMAIL: BriefcaseBusiness,
  GENERATE_DOCUMENT: FileText,
  GENERATE_PRESENTATION: Presentation,
  AI_CONTENT: Sparkles,
};

function Sidebar({ activeSection, onNavigate }) {
  const menuItems = [
    { name: "Overview", icon: Home },
    { name: "Profile", icon: UserRound },
    { name: "Settings", icon: Settings },
    { name: "Reports", icon: FileChartColumn },
  ];

  return (
    <aside className="w-[275px] shrink-0 min-h-screen flex flex-col border-r border-[#292D49] bg-[#111426]">
      <div className="h-[130px] flex items-center px-7 gap-3 border-b border-[#292D49]">
        <div className="w-14 h-14 rounded-2xl bg-gradient-to-br from-violet-500 to-indigo-700 flex items-center justify-center shadow-lg shadow-violet-950/40">
          <span className="text-4xl font-black italic text-white">
            R
          </span>
        </div>

        <div>
          <h1 className="text-2xl font-bold tracking-tight">
            RunForge
          </h1>
          <p className="text-[10px] text-slate-400 mt-1">
            Automate · Execute · Achieve
          </p>
        </div>
      </div>

      <nav className="p-3 pt-7 space-y-2">
        {menuItems.map(({ name, icon: Icon }) => (
          <button
            key={name}
            onClick={() => { if (["Overview", "Settings", "Reports"].includes(name)) onNavigate(name); }}
            className={`w-full flex items-center gap-5 px-5 py-4 rounded-xl text-left transition ${
              activeSection === name
                ? "bg-gradient-to-r from-violet-700/80 to-indigo-700/30 border border-violet-500/40 text-white shadow-lg shadow-violet-950/20"
                : "text-slate-300 hover:bg-white/5"
            }`}
          >
            <Icon size={21} />
            <span className="text-sm font-medium">{name}</span>
          </button>
        ))}
      </nav>

      <div className="mx-7 my-5 border-t border-[#30334C]" />

      <div className="px-8 flex items-center gap-3 text-slate-400 text-xs">
        <Sparkles size={17} className="text-violet-400" />
        More Features Coming Soon...
      </div>

      <div className="mt-auto p-5">
        <div className="rounded-2xl border border-violet-400/20 bg-gradient-to-br from-[#242044] to-[#17192D] p-5 text-center">
          <Rocket
            size={65}
            className="mx-auto text-violet-400 mb-4"
          />
          <p className="font-semibold text-sm">
            Build. Automate. Grow.
          </p>
          <p className="text-xs text-slate-400 mt-2">
            With RunForge{" "}
            <span className="text-violet-400">♥</span>
          </p>
        </div>
      </div>
    </aside>
  );
}

function Topbar() {
  return (
    <header className="h-[73px] flex items-center justify-end gap-5 px-7 border-b border-[#24283E]">
      <button className="flex items-center gap-2 text-sm text-slate-300">
        <span className="w-2.5 h-2.5 rounded-full bg-green-400 shadow-[0_0_12px_#4ade80]" />
        Local
        <ChevronDown size={17} />
      </button>

      <div className="h-8 border-l border-[#30334C]" />

      <button className="w-10 h-10 rounded-full bg-[#252641] border border-violet-400/20 flex items-center justify-center font-semibold text-sm">
        PB
      </button>
    </header>
  );
}

function StatCard({ item }) {
  const Icon = item.icon;

  return (
    <div className="relative min-h-[142px] overflow-hidden rounded-2xl border border-[#303550] bg-gradient-to-br from-[#1E2239] via-[#1A1D32] to-[#171A2D] p-5 shadow-lg shadow-black/10">
      <div className="absolute inset-x-0 top-0 h-px bg-gradient-to-r from-transparent via-violet-400/40 to-transparent" />
      <div className="flex h-full flex-col justify-between gap-5">
        <div className="flex items-center justify-between gap-3">
          <p className="text-[var(--rf-text-secondary)] text-sm font-medium">{item.label}</p>
          <Icon size={18} strokeWidth={1.8} className="shrink-0" style={{ color: "var(--rf-accent)" }} />
        </div>
        <p className="text-[var(--rf-text-primary)] text-3xl font-semibold tracking-tight">{item.value}</p>
      </div>
    </div>
  );
}

function Panel({ title, icon: Icon, children, action }) {
  return (
    <section className="rounded-2xl border border-[#2D324E] bg-gradient-to-br from-[#191D32] to-[#15182B] p-5 lg:p-6 min-w-0 shadow-lg shadow-black/10">
      <div className="flex items-center justify-between gap-3 mb-5">
        <h2 className="flex items-center gap-3 font-semibold tracking-tight text-[15px] text-slate-100">
          <Icon size={18} className="text-violet-300" />
          {title}
        </h2>
        {action}
      </div>
      {children}
    </section>
  );
}

function TaskOverview({ jobs }) {
  const [range, setRange] = useState("7d");
  const taskDistribution = getTaskOverviewDistribution(jobs, range);
  const totalJobs = taskDistribution.reduce((total, item) => total + item.value, 0);
  const rangeLabels = { "1h": "Last hour", "24h": "Last 24 hours", "7d": "Last 7 days", "30d": "Last 30 days" };

  return (
    <Panel
      title="Task Overview"
      icon={BarChart3}
      action={
        <div className="relative">
          <select
            aria-label="Task Overview date range"
            value={range}
            onChange={event => setRange(event.target.value)}
            className="appearance-none rounded-lg bg-[#252945] border border-[#343858] pl-3 pr-8 py-2 text-xs text-slate-300 cursor-pointer focus:outline-none focus:ring-2 focus:ring-violet-500/60"
          >
            {TASK_OVERVIEW_RANGES.map(option => <option key={option} value={option}>{rangeLabels[option]}</option>)}
          </select>
          <ChevronDown size={14} className="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400" />
        </div>
      }
    >
      <div className="grid grid-cols-1 sm:grid-cols-2 items-center gap-3">
        <div className="relative h-[220px]">
          <ResponsiveContainer width="100%" height="100%">
            <PieChart>
              <Pie
                data={taskDistribution}
                dataKey="value"
                nameKey="name"
                cx="50%"
                cy="50%"
                innerRadius={67}
                outerRadius={94}
                paddingAngle={2}
                stroke="none"
              >
                {taskDistribution.map((entry) => (
                  <Cell key={entry.name} fill={entry.color} />
                ))}
              </Pie>

              <Tooltip
                contentStyle={{
                  background: "var(--rf-tooltip)",
                  border: "1px solid var(--rf-border)",
                  borderRadius: "10px",
                  color: "var(--rf-text-primary)",
                }}
              />
            </PieChart>
          </ResponsiveContainer>

          <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none">
            <span className="text-3xl font-bold">{totalJobs}</span>
            <span className="text-xs text-slate-400 mt-1">
              Total Jobs
            </span>
          </div>
        </div>

        <div className="space-y-5">
          {taskDistribution.map((item) => (
            <div
              key={item.name}
              className="flex items-center justify-between gap-2 text-sm"
            >
              <div className="flex items-center gap-3">
                <span
                  className="w-3 h-3 rounded-full"
                  style={{ background: item.color }}
                />
                <span className="text-slate-300">{item.name}</span>
              </div>

              <span className="font-medium">{(totalJobs ? (item.value / totalJobs) * 100 : 0).toFixed(1)}%</span>
            </div>
          ))}
        </div>
      </div>
    </Panel>
  );
}

function PerformanceTrend({ performanceData }) {
  return (
    <Panel
      title="Performance Trend"
      icon={Activity}
      action={
        <div className="flex gap-3 text-xs">
          <span className="flex items-center gap-1.5">
            <span className="w-2.5 h-2.5 rounded-full bg-violet-500" />
            Completed
          </span>

          <span className="flex items-center gap-1.5">
            <span className="w-2.5 h-2.5 rounded-full bg-red-400" />
            Failed
          </span>
        </div>
      }
    >
      <div className="h-[235px] w-full">
        <ResponsiveContainer width="100%" height="100%">
          <LineChart
            data={performanceData}
            margin={{ top: 8, right: 5, left: -20, bottom: 0 }}
          >
            <CartesianGrid
              stroke="var(--rf-border)"
              strokeDasharray="3 3"
            />

            <XAxis
              dataKey="day"
              tick={{ fill: "var(--rf-text-secondary, #A6A9C0)", fontSize: 11 }}
              axisLine={false}
              tickLine={false}
            />

            <YAxis
              allowDecimals={false}
              tick={{ fill: "var(--rf-text-secondary, #A6A9C0)", fontSize: 11 }}
              axisLine={false}
              tickLine={false}
            />

            <Tooltip
              contentStyle={{
                background: "var(--rf-tooltip)",
                border: "1px solid var(--rf-border)",
                borderRadius: "10px",
                color: "var(--rf-text-primary)",
              }}
            />

            <Line
              type="monotone"
              dataKey="completed"
              stroke="var(--rf-accent)"
              strokeWidth={3}
              dot={{
                r: 4,
                fill: "var(--rf-accent)",
                stroke: "#fff",
                strokeWidth: 1,
              }}
            />

            <Line
              type="monotone"
              dataKey="failed"
              stroke="#FF555F"
              strokeWidth={2.5}
              dot={{ r: 3, fill: "#FF555F" }}
            />
          </LineChart>
        </ResponsiveContainer>
      </div>
    </Panel>
  );
}

function RecentTasks({ recentTasks, onViewAll }) {
  const statusStyles = {
    COMPLETED: "bg-green-500/20 text-green-400",
    RUNNING: "bg-blue-500/20 text-blue-400",
    FAILED: "bg-red-500/20 text-red-400",
    QUEUED: "bg-yellow-500/20 text-yellow-400",
  };

  return (
    <Panel
      title="Recent Tasks"
      icon={BriefcaseBusiness}
      action={
        <button onClick={onViewAll} className="text-sm text-blue-400 flex items-center gap-2 hover:text-blue-300">
          View All <ArrowRight size={16} />
        </button>
      }
    >
      <div className="space-y-1">
        {recentTasks.length === 0 && <p className="py-6 text-center text-sm text-slate-500">No recent jobs</p>}
        {recentTasks.map((task) => {
          const Icon = TYPE_ICONS[task.type] || BriefcaseBusiness;

          return (
            <div
              key={task.id}
              className="flex items-center gap-3 py-2.5 border-b border-[#292D49] last:border-0"
            >
              <Icon size={21} className="text-violet-400" />

              <span className="text-xs sm:text-sm flex-1 min-w-0 truncate text-slate-200">
                {task.title}
              </span>

              <span
                className={`text-[10px] sm:text-xs font-semibold px-3 py-1.5 rounded-full whitespace-nowrap ${statusStyles[task.status]}`}
              >
                {task.status}
              </span>

              <span className="text-[10px] sm:text-xs text-slate-400 w-12 text-right whitespace-nowrap">
                {task.time}
              </span>
            </div>
          );
        })}
      </div>
    </Panel>
  );
}

function ExecutionTime({ executionData, averageExecutionTimeMs }) {
  const [range, setRange] = useState("24h");
  const ranges = ["1h", "24h", "7d", "30d"];

  return (
    <Panel
      title="Execution Time"
      icon={Timer}
      action={
        <div className="flex gap-1">
          {ranges.map((value) => (
            <button
              key={value}
              onClick={() => setRange(value)}
              className={`rounded-lg border px-2.5 py-1.5 text-xs transition ${
                range === value
                  ? "bg-violet-600 border-violet-400 text-white shadow-lg shadow-violet-900/40"
                  : "bg-[#171A2C] border-[#303550] text-slate-400 hover:text-white"
              }`}
            >
              {value}
            </button>
          ))}
        </div>
      }
    >
      <div className="mt-3">
        <p className="text-5xl font-bold tracking-tight">
          {formatDuration(averageExecutionTimeMs)}
        </p>

        <p className="text-sm text-slate-400 mt-3">
          Avg. Execution Time
        </p>
      </div>

      <div className="h-[125px] mt-5">
        <ResponsiveContainer width="100%" height="100%">
          <AreaChart data={executionData}>
            <defs>
              <linearGradient
                id="executionFill"
                x1="0"
                y1="0"
                x2="0"
                y2="1"
              >
                <stop
                  offset="0%"
                  stopColor="var(--rf-accent)"
                  stopOpacity={0.35}
                />
                <stop
                  offset="100%"
                  stopColor="var(--rf-accent)"
                  stopOpacity={0.01}
                />
              </linearGradient>
            </defs>

            <Area
              type="monotone"
              dataKey="value"
              stroke="var(--rf-accent)"
              strokeWidth={2.5}
              fill="url(#executionFill)"
            />
            <XAxis dataKey="index" hide />
          </AreaChart>
        </ResponsiveContainer>
      </div>

      <p className="text-[10px] text-slate-500">
        Selected period: {range}
      </p>
    </Panel>
  );
}

function JobTypeDistribution({ typeDistribution }) {
  return (
    <Panel title="Job Type Distribution" icon={BriefcaseBusiness}>
      <div className="grid grid-cols-1 sm:grid-cols-2 items-center gap-3">
        <div className="relative h-[200px]">
          <ResponsiveContainer width="100%" height="100%">
            <PieChart>
              <Pie data={typeDistribution} dataKey="value" nameKey="name" cx="50%" cy="50%" innerRadius={55} outerRadius={82} paddingAngle={2} stroke="none">
                {typeDistribution.map(item => <Cell key={item.name} fill={item.color} />)}
              </Pie>
              <Tooltip contentStyle={{ background: "var(--rf-tooltip)", border: "1px solid var(--rf-border)", borderRadius: "10px", color: "var(--rf-text-primary)" }} />
            </PieChart>
          </ResponsiveContainer>
        </div>
        <div className="space-y-4">
          {typeDistribution.map((item) => (
            <div key={item.name} className="flex items-center justify-between gap-3 text-xs">
              <div className="flex items-center gap-2 min-w-0">
                <span className="w-3 h-3 rounded-full shrink-0" style={{ background: item.color }} />
                <span className="truncate text-slate-300">{item.name}</span>
              </div>
              <span className="font-medium">{item.value}</span>
            </div>
          ))}
        </div>
      </div>
    </Panel>
  );
}

export default function Dashboard() {
  const [showEmailForm, setShowEmailForm] = useState(false);
  const [activeSection, setActiveSection] = useState("Overview");
  const [activeTab, setActiveTab] = useState("Metrics");
  const [focusJobId, setFocusJobId] = useState(null);

  const [jobs, setJobs] = useState([]);
  const [jobsLoading, setJobsLoading] = useState(false);
  const [jobsError, setJobsError] = useState("");
  const [clearingJobs, setClearingJobs] = useState(false);

  const [showTaskSelector, setShowTaskSelector] = useState(false);
  const [showDocumentForm, setShowDocumentForm] = useState(false);
  const [showPresentationForm, setShowPresentationForm] = useState(false);
  const [showAiContentForm, setShowAiContentForm] = useState(false);

  const dashboardMetrics = getDashboardMetrics(jobs);
  const stats = [
    { label: "Total Jobs", value: dashboardMetrics.totalJobs, icon: BriefcaseBusiness },
    { label: "Completed", value: dashboardMetrics.COMPLETED, icon: CheckCircle2 },
    { label: "Failed", value: dashboardMetrics.FAILED, icon: CircleAlert },
    { label: "Success Rate", value: `${dashboardMetrics.successRate.toFixed(1)}%`, icon: Activity },
  ];

  // Fetch jobs from Spring Boot backend
  const fetchJobs = useCallback(async (showLoader = false) => {
    if (showLoader) {
      setJobsLoading(true);
    }

    setJobsError("");

    try {
      setJobs(await listJobs());
    } catch (error) {
      setJobsError(
        error.message || "Unable to connect to RunForge backend."
      );
    } finally {
      if (showLoader) {
        setJobsLoading(false);
      }
    }
  }, []);

  const clearAllJobs = async () => {
    if (!window.confirm("Clear all job history? This removes job records only. Generated files and other content will be preserved.")) {
      return;
    }

    setClearingJobs(true);
    setJobsError("");
    try {
      const response = await fetch(API_URL, { method: "DELETE" });
      if (!response.ok) {
        throw new Error("Unable to clear jobs from the server.");
      }
      setJobs([]);
      await fetchJobs();
    } catch (error) {
      setJobsError(error.message || "Unable to clear jobs.");
    } finally {
      setClearingJobs(false);
    }
  };

  // Initial fetch and automatic refresh every 5 seconds
  useEffect(() => {
    const initialFetchId = window.setTimeout(() => fetchJobs(true), 0);

    const intervalId = setInterval(() => {
      fetchJobs();
    }, 5000);

    return () => {
      window.clearTimeout(initialFetchId);
      clearInterval(intervalId);
    };
  }, [fetchJobs]);

  // Add a newly created job without duplicating it
  const addJobToList = (job) => {
    if (!job) return;

    setJobs((previousJobs) => [
      job,
      ...previousJobs.filter(
        (existingJob) =>
          (existingJob.id || existingJob.jobId) !==
          (job.id || job.jobId)
      ),
    ]);
  };

  return (
    <div className="dashboard-shell min-h-screen bg-[#0D1020] text-slate-100 flex">
      <Sidebar activeSection={activeSection} onNavigate={section => { setActiveSection(section); if (section === "Overview") setActiveTab("Metrics"); }} />

      <main className="flex-1 min-w-0">
        <Topbar />

        <div className="p-5 lg:p-7 space-y-6 max-w-[1800px] mx-auto">
          {/* Dashboard Header */}
          {activeSection === "Settings" ? (
            <ThemeSettings />
          ) : activeSection === "Reports" ? (
            <Reports jobs={jobs} jobsLoading={jobsLoading} jobsError={jobsError} onRefresh={() => fetchJobs(true)} />
          ) : <>
          <section className="flex flex-wrap items-center justify-between gap-5">
            <div>
              <h1 className="text-3xl lg:text-4xl font-bold tracking-tight">
                RunForge{" "}
                <span className="text-violet-500 italic">
                  Engine
                </span>
              </h1>

              <p className="text-slate-400 mt-2 text-sm lg:text-base">
                Your task automation engine is running smoothly 🚀
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-3">
              <div className="flex items-center gap-2 rounded-2xl border border-green-500/20 bg-green-500/10 px-5 py-3">
                <Laptop
                  size={22}
                  className="text-green-400"
                />

                <span className="text-sm font-semibold text-green-400">
                  Local connection
                </span>
              </div>

              <button
                onClick={() => setShowTaskSelector(true)}
                className="flex items-center gap-2 rounded-xl bg-violet-600 hover:bg-violet-500 px-5 py-3 text-sm font-semibold text-white shadow-lg shadow-violet-950/30 transition"
              >
                <Plus size={18} />
                Add Task
              </button>
            </div>

            {/* Dashboard Navigation */}
            <DashboardNavbar
              activeTab={activeTab}
              onTabChange={setActiveTab}
            />
          </section>

          {/* Metrics Page */}
          {activeTab === "Metrics" && (
            <>
              <section className="grid grid-cols-1 min-[520px]:grid-cols-2 2xl:grid-cols-4 gap-4 lg:gap-5">
                {stats.map((item) => (
                  <StatCard
                    key={item.label}
                    item={item}
                  />
                ))}
              </section>

              <section className="grid grid-cols-1 2xl:grid-cols-2 gap-4">
                <TaskOverview jobs={jobs} />
                <PerformanceTrend performanceData={dashboardMetrics.performanceData} />
              </section>

              <section className="grid grid-cols-1 2xl:grid-cols-3 gap-4">
                <JobTypeDistribution typeDistribution={dashboardMetrics.typeDistribution} />
                <RecentTasks recentTasks={dashboardMetrics.recentJobs} onViewAll={() => navigateToJobsTab(setActiveTab)} />
                <ExecutionTime executionData={dashboardMetrics.executionData} averageExecutionTimeMs={dashboardMetrics.averageExecutionTimeMs} />
              </section>
            </>
          )}

          {/* Jobs Page */}
          {activeTab === "Jobs" && (
            <>
              {jobsLoading && (
                <p className="text-sm text-violet-400">
                  Loading jobs from PostgreSQL...
                </p>
              )}

              {jobsError && (
                <div className="rounded-xl border border-red-500/20 bg-red-500/10 p-4 text-sm text-red-400">
                  {jobsError}

                  <button
                    onClick={() => fetchJobs(true)}
                    className="ml-3 underline"
                  >
                    Retry
                  </button>
                </div>
              )}

              <Jobs
                jobs={jobs}
                focusJobId={focusJobId}
                onClearJobs={clearAllJobs}
                clearingJobs={clearingJobs}
                onRefinementCreated={async (job) => {
                  addJobToList(job);
                  setActiveTab("Jobs");
                  await fetchJobs();
                }}
              />
            </>
          )}

          {/* Schedulers Page */}
          {activeTab === "Schedulers" && (
            <Schedulers onOpenJob={jobId => { setFocusJobId(jobId); setActiveTab("Jobs"); }} />
          )}
          </>}

          <footer className="text-center text-xs text-slate-600 py-2">
            RunForge · Automate · Execute · Achieve
          </footer>
        </div>
      </main>

      {/* Task Selector */}
      {showTaskSelector && (
        <TaskSelector
          onClose={() => setShowTaskSelector(false)}
          onSelect={(taskType) => {
            setShowTaskSelector(false);

            if (taskType === "email") {
              setShowEmailForm(true);
            } else if (taskType === "document") {
              setShowDocumentForm(true);
            } else if (taskType === "presentation") {
              setShowPresentationForm(true);
            } else if (taskType === "ai-content") {
              setShowAiContentForm(true);
            }
          }}
        />
      )}

      {/* Document Task Form */}
      {showDocumentForm && (
        <DocumentTaskForm
          onClose={() => setShowDocumentForm(false)}
          onTaskCreated={async () => {
            // Close document form
            setShowDocumentForm(false);

            // Navigate to Jobs
            setActiveTab("Jobs");

            // Refresh jobs from PostgreSQL
            await fetchJobs();
          }}
        />
      )}

      {/* Email Task Form */}
      {showEmailForm && (
        <EmailTaskForm
          onClose={() => setShowEmailForm(false)}
          onTaskCreated={async (job) => {
            console.log("Job added to RunForge:", job);

            addJobToList(job);

            setShowEmailForm(false);
            setActiveTab("Jobs");

            await fetchJobs();
          }}
        />
      )}

      {/* Presentation Task Form */}
      {showPresentationForm && (
        <PresentationTaskForm
          onClose={() => setShowPresentationForm(false)}
          onTaskCreated={async (job) => {
            console.log("Presentation task added:", job);

            addJobToList(job);

            setShowPresentationForm(false);
            setActiveTab("Jobs");

            await fetchJobs();
          }}
        />
      )}

      {showAiContentForm && (
        <AiContentTaskForm
          onClose={() => setShowAiContentForm(false)}
          onTaskCreated={async (job) => {
            addJobToList(job);
            setShowAiContentForm(false);
            setActiveTab("Jobs");
            await fetchJobs();
          }}
        />
      )}
    </div>
  );
}
