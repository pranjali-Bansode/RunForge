
import { useEffect, useRef, useState } from "react";
import {
  BriefcaseBusiness,
  Clock3,
  CheckCircle2,
  CircleAlert,
  Download,
  Trash2,
  Eye,
  Clipboard,
  WandSparkles,
  Columns2,
} from "lucide-react";
import AiContentResultPanel from "./AiContentResultPanel";
import { copyAiContent, getAiPayload, hasGeneratedAiResult } from "./aiContentWorkspace";

const API_BASE_URL = "http://localhost:8081/api";

function getJobPayload(job) {
  return getAiPayload(job);
}

function getJobDetails(job) {
  const payload = getJobPayload(job);
  const type = (job.type || "").toUpperCase();

  let title =
    job.title ||
    job.taskName ||
    job.name ||
    payload.title ||
    payload.subject ||
    "";

  let typeLabel = "Custom Task";

  switch (type) {
    case "SEND_EMAIL":
      typeLabel = "Email Writing";
      title = title || "Email Task";
      break;

    case "GENERATE_DOCUMENT":
      typeLabel = "Document Writing";
      title = title || "Document Task";
      break;

    case "GENERATE_PRESENTATION":
      typeLabel = "Presentation Creation";
      title = title || "Presentation Task";
      break;

    case "AI_CONTENT":
      typeLabel = "AI Content";
      title = title || "AI Content Task";
      break;

    default:
      title = title || "Untitled Job";
  }

  return { title, typeLabel };
}

export default function Jobs({ jobs = [], onClearJobs, clearingJobs = false, onRefinementCreated, focusJobId = null }) {
  const [selectedAiJob, setSelectedAiJob] = useState(null);
  const [panelMode, setPanelMode] = useState("preview");
  const [copyNotice, setCopyNotice] = useState(null);
  const lastFocusedJobId = useRef(null);

  useEffect(() => {
    if (!focusJobId || lastFocusedJobId.current === focusJobId) return;
    const found = jobs.some(job => (job.id || job.jobId) === focusJobId);
    if (!found) return;
    lastFocusedJobId.current = focusJobId;
    window.requestAnimationFrame(() => document.getElementById(`job-${focusJobId}`)?.scrollIntoView({ behavior: "smooth", block: "center" }));
  }, [focusJobId, jobs]);

  const copyAiResult = async (result) => {
    try {
      await copyAiContent(navigator.clipboard, result);
      setCopyNotice({ type: "success", text: "AI Content copied." });
    } catch (error) {
      setCopyNotice({ type: "error", text: error.message || "Unable to copy AI Content." });
    }
    window.setTimeout(() => setCopyNotice(null), 3500);
  };

  const statusStyles = {
    QUEUED:
      "bg-yellow-500/15 text-yellow-400 border-yellow-500/20",
    RUNNING:
      "bg-blue-500/15 text-blue-400 border-blue-500/20",
    COMPLETED:
      "bg-green-500/15 text-green-400 border-green-500/20",
    FAILED:
      "bg-red-500/15 text-red-400 border-red-500/20",
  };

  const statusIcons = {
    QUEUED: Clock3,
    RUNNING: Clock3,
    COMPLETED: CheckCircle2,
    FAILED: CircleAlert,
  };

  return (
    <div className="space-y-6">
      {/* Header */}
      <div>
        <h2 className="text-2xl font-bold">Jobs</h2>
        <p className="text-sm text-slate-400 mt-1">
          Monitor and manage your submitted tasks.
        </p>
      </div>

      {/* Job Statistics */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div className="rounded-xl border border-[#292D49] bg-[#191D32] p-5">
          <p className="text-sm text-slate-400">Total Jobs</p>
          <p className="text-3xl font-bold mt-2">
            {jobs.length}
          </p>
        </div>

        <div className="rounded-xl border border-[#292D49] bg-[#191D32] p-5">
          <p className="text-sm text-slate-400">Queued</p>
          <p className="text-3xl font-bold text-yellow-400 mt-2">
            {
              jobs.filter(
                (job) =>
                  job.status?.toUpperCase() === "QUEUED"
              ).length
            }
          </p>
        </div>

        <div className="rounded-xl border border-[#292D49] bg-[#191D32] p-5">
          <p className="text-sm text-slate-400">Completed</p>
          <p className="text-3xl font-bold text-green-400 mt-2">
            {
              jobs.filter(
                (job) =>
                  job.status?.toUpperCase() === "COMPLETED"
              ).length
            }
          </p>
        </div>
      </div>

      {/* All Jobs */}
      <div className="rounded-2xl border border-[#292D49] bg-[#191D32] overflow-hidden">
        <div className="p-5 border-b border-[#292D49] flex items-center justify-between gap-4">
          <h3 className="font-semibold flex items-center gap-2">
            <BriefcaseBusiness
              size={19}
              className="text-violet-400"
            />
            All Jobs
          </h3>
          <button
            type="button"
            onClick={onClearJobs}
            disabled={jobs.length === 0 || clearingJobs}
            className="inline-flex items-center gap-2 rounded-lg border border-red-500/30 px-3 py-2 text-xs font-semibold text-red-300 hover:bg-red-500/10 disabled:cursor-not-allowed disabled:opacity-40"
          >
            <Trash2 size={15} />
            {clearingJobs ? "Clearing..." : "Clear all jobs"}
          </button>
        </div>

        {jobs.length === 0 ? (
          <div className="py-16 text-center">
            <BriefcaseBusiness
              size={40}
              className="mx-auto text-slate-600 mb-3"
            />

            <p className="text-slate-300 font-medium">
              No jobs yet
            </p>

            <p className="text-sm text-slate-500 mt-2">
              Create a task using Add Task to see it here.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="text-slate-400 bg-[#15182B]">
                <tr>
                  <th className="px-5 py-4">Job</th>
                  <th className="px-5 py-4">Job ID</th>
                  <th className="px-5 py-4">Status</th>
                  <th className="px-5 py-4">Created At</th>
                  <th className="px-5 py-4">Duration</th>
                  <th className="px-5 py-4">Action</th>
                </tr>
              </thead>

              <tbody>
                {jobs.map((job, index) => {
                  const status =
                    job.status?.toUpperCase() || "QUEUED";

                  const StatusIcon =
                    statusIcons[status] || Clock3;

                  const { title, typeLabel } =
                    getJobDetails(job);
                  const payload = getJobPayload(job);

                  const jobId = job.id || job.jobId;

                  const isPresentation =
                    job.type?.toUpperCase() ===
                    "GENERATE_PRESENTATION";
                  const isAiContent = job.type?.toUpperCase() === "AI_CONTENT";

                  return (
                    <tr
                      key={jobId || index}
                      id={jobId ? `job-${jobId}` : undefined}
                      className={`border-t border-[#292D49] hover:bg-white/[0.02] ${focusJobId === jobId ? "bg-violet-500/[0.09] ring-1 ring-inset ring-violet-400/30" : ""}`}
                    >
                      {/* Job Name */}
                      <td className="px-5 py-4">
                        <p className="text-slate-200 font-medium">
                          {title}
                        </p>

                        <p className="text-xs text-violet-400 mt-1">
                          {typeLabel}
                        </p>
                        {isAiContent && <p className="text-xs text-slate-500 mt-1">{(payload.operation || "").replaceAll("_", " ")}</p>}
                      </td>

                      {/* Job ID */}
                      <td className="px-5 py-4 text-slate-400">
                        {jobId || `JOB-${index + 1}`}
                      </td>

                      {/* Status */}
                      <td className="px-5 py-4">
                        <span
                          className={`inline-flex items-center gap-2 rounded-full border px-3 py-1 text-xs font-semibold ${
                            statusStyles[status] ||
                            statusStyles.QUEUED
                          }`}
                        >
                          <StatusIcon size={13} />
                          {status}
                        </span>
                      </td>

                      {/* Created At */}
                      <td className="px-5 py-4 text-slate-400 whitespace-nowrap">
                        {job.createdAt
                          ? new Date(
                              job.createdAt
                            ).toLocaleString()
                          : "Recently added"}
                      </td>

                      <td className="px-5 py-4 text-slate-400 whitespace-nowrap">
                        {job.executionDurationMs == null ? "—" : `${(job.executionDurationMs / 1000).toFixed(1)} s`}
                      </td>

                      {/* Actions */}
                      <td className="px-5 py-4 whitespace-nowrap">
                        {isPresentation && status === "COMPLETED" && jobId && (
                          <a
                            href={`${API_BASE_URL}/presentations/${jobId}/download`}
                            className="inline-flex items-center gap-2 rounded-lg bg-violet-600 hover:bg-violet-500 px-3 py-2 text-xs font-semibold text-white transition"
                          >
                            <Download size={15} />
                            Download PPTX
                          </a>
                        )}

                        {isPresentation && status === "RUNNING" && (
                          <span className="text-xs text-blue-400">
                            Generating...
                          </span>
                        )}

                        {isPresentation && status === "QUEUED" && (
                          <span className="text-xs text-yellow-400">
                            Waiting...
                          </span>
                        )}

                        {isPresentation && status === "FAILED" && (
                          <span className="text-xs text-red-400">
                            Generation failed
                          </span>
                        )}

                        {isAiContent && hasGeneratedAiResult(job) && (
                          <div className="grid max-w-[220px] grid-cols-2 gap-1.5 whitespace-normal">
                            <button type="button" onClick={() => { setSelectedAiJob(job); setPanelMode("preview"); }} className="inline-flex items-center justify-center gap-1 rounded-md border border-violet-400/20 bg-violet-500/10 px-2 py-1.5 text-[11px] font-medium text-violet-200 hover:bg-violet-500/20" aria-label={`Preview ${title}`}><Eye size={13}/>Preview</button>
                            <button type="button" onClick={() => copyAiResult(job.result)} className="inline-flex items-center justify-center gap-1 rounded-md border border-white/10 px-2 py-1.5 text-[11px] font-medium text-slate-300 hover:bg-white/5" aria-label={`Copy ${title}`}><Clipboard size={13}/>Copy</button>
                            <button type="button" onClick={() => { setSelectedAiJob(job); setPanelMode("refine"); }} className="inline-flex items-center justify-center gap-1 rounded-md border border-white/10 px-2 py-1.5 text-[11px] font-medium text-slate-300 hover:bg-white/5" aria-label={`Refine ${title}`}><WandSparkles size={13}/>Refine</button>
                            <button type="button" onClick={() => { setSelectedAiJob(job); setPanelMode("compare"); }} className="inline-flex items-center justify-center gap-1 rounded-md border border-white/10 px-2 py-1.5 text-[11px] font-medium text-slate-300 hover:bg-white/5" aria-label={`Compare ${title}`}><Columns2 size={13}/>Compare</button>
                          </div>
                        )}
                        {isAiContent && status === "COMPLETED" && !hasGeneratedAiResult(job) && <span className="text-xs text-slate-500">Result unavailable</span>}
                        {isAiContent && status === "FAILED" && <span className="whitespace-normal text-xs text-red-400">{job.failureReason || "AI Content generation failed."}</span>}
                        {isAiContent && status === "QUEUED" && <span className="text-xs text-yellow-400">Waiting...</span>}
                        {isAiContent && status === "RUNNING" && <span className="text-xs text-blue-400">Generating...</span>}

                        {!isPresentation && !isAiContent && (
                          <span className="text-xs text-slate-500">
                            —
                          </span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {copyNotice && <div role={copyNotice.type === "error" ? "alert" : "status"} className={`fixed bottom-5 right-5 z-[70] rounded-xl border px-4 py-3 text-sm shadow-xl ${copyNotice.type === "success" ? "border-green-500/20 bg-[#14241f] text-green-200" : "border-red-500/20 bg-[#2a171c] text-red-200"}`}>{copyNotice.text}</div>}

      {selectedAiJob && <AiContentResultPanel
        job={selectedAiJob}
        jobs={jobs}
        initialMode={panelMode}
        onClose={() => setSelectedAiJob(null)}
        onRefinementCreated={onRefinementCreated}
        onSelectJob={parent => { setSelectedAiJob(parent); setPanelMode("preview"); }}
      />}
    </div>
  );
}
