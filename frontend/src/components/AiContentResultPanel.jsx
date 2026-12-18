import { useEffect, useMemo, useState } from "react";
import { Check, Clipboard, Columns2, LoaderCircle, WandSparkles, X } from "lucide-react";
import { copyAiContent, getAiComparison, getAiPayload, parseAiContentBlocks } from "./aiContentWorkspace";

const API_URL = "http://localhost:8081/api/jobs";

function ContentView({ value, json = false }) {
  const blocks = useMemo(() => parseAiContentBlocks(value, json), [json, value]);
  if (!value?.trim()) return <p className="text-sm text-slate-400">No content is available for this job.</p>;
  if (json) return <pre className="whitespace-pre-wrap break-words rounded-xl border border-white/10 bg-[#0b0e19] p-4 font-mono text-xs leading-6 text-violet-100">{blocks[0]?.text}</pre>;
  return <div className="space-y-4">{blocks.map((block, index) => {
    if (block.type === "heading") {
      const Tag = `h${block.level}`;
      return <Tag key={`h-${index}`} className="font-semibold text-white">{block.text}</Tag>;
    }
    if (block.type === "ul" || block.type === "ol") {
      const Tag = block.type;
      return <Tag key={`list-${index}`} className={`${block.type === "ul" ? "list-disc" : "list-decimal"} space-y-1 pl-6 leading-7 text-slate-200`}>{block.items.map((item, itemIndex) => <li key={`${itemIndex}-${item}`}>{item}</li>)}</Tag>;
    }
    if (block.type === "code") return <pre key={`code-${index}`} className="overflow-x-auto whitespace-pre-wrap rounded-xl border border-white/10 bg-[#0b0e19] p-4 font-mono text-xs leading-6 text-violet-100">{block.text}</pre>;
    return <p key={`p-${index}`} className="whitespace-pre-wrap leading-7 text-slate-200">{block.text}</p>;
  })}</div>;
}

function operationLabel(operation = "AI Content") {
  return operation.toLowerCase().split("_").map(word => word.charAt(0).toUpperCase() + word.slice(1)).join(" ");
}

export default function AiContentResultPanel({ job, jobs = [], initialMode = "preview", onClose, onRefinementCreated, onSelectJob }) {
  const [mode, setMode] = useState(initialMode);
  const [instruction, setInstruction] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState("");
  const [queuedId, setQueuedId] = useState("");
  const [notice, setNotice] = useState(null);
  const payload = getAiPayload(job);
  const output = typeof job?.result === "string" ? job.result : "";
  const isJson = payload.outputFormat?.toUpperCase() === "JSON";
  const ancestors = useMemo(() => {
    const byId = new Map(jobs.map(item => [item.id || item.jobId, item]));
    const chain = [];
    let parentId = job?.parentJobId;
    const seen = new Set();
    while (parentId && !seen.has(parentId)) {
      seen.add(parentId);
      const parent = byId.get(parentId);
      if (!parent) break;
      chain.unshift(parent);
      parentId = parent.parentJobId;
    }
    return chain;
  }, [job, jobs]);

  useEffect(() => {
    const onKeyDown = event => { if (event.key === "Escape") onClose(); };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [onClose]);

  const copy = async text => {
    try {
      await copyAiContent(navigator.clipboard, text);
      setNotice({ type: "success", message: "Content copied to clipboard." });
    } catch (error) {
      setNotice({ type: "error", message: error.message || "Unable to copy content." });
    }
    window.setTimeout(() => setNotice(null), 3500);
  };

  const refine = async event => {
    event.preventDefault();
    if (!instruction.trim()) { setSubmitError("Enter an instruction for the refinement."); return; }
    if (submitting || queuedId) return;
    setSubmitting(true); setSubmitError("");
    try {
      const response = await fetch(`${API_URL}/${encodeURIComponent(job.id || job.jobId)}/refine`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ instructions: instruction.trim() }),
      });
      if (!response.ok) {
        const body = await response.text();
        let message = body;
        try { const parsedBody = JSON.parse(body); message = parsedBody.detail || parsedBody.message || body; } catch { /* response may be plain text */ }
        throw new Error(message || "Unable to queue this refinement.");
      }
      const createdJob = await response.json();
      setQueuedId(createdJob.id || createdJob.jobId || "queued");
      onRefinementCreated?.(createdJob);
    } catch (error) {
      setSubmitError(error.message || "Unable to queue this refinement.");
    } finally { setSubmitting(false); }
  };

  const title = payload.title || "AI Content Task";
  const { input } = getAiComparison(job);
  const completed = job?.status?.toUpperCase() === "COMPLETED";

  return <div className="fixed inset-0 z-[60] flex justify-end bg-black/45" onMouseDown={event => { if (event.target === event.currentTarget) onClose(); }}>
    <aside role="dialog" aria-modal="true" aria-labelledby="ai-result-title" className="ai-result-panel flex h-full w-full max-w-3xl flex-col border-l border-white/10 bg-[#111421] shadow-2xl">
      <header className="border-b border-white/10 bg-gradient-to-r from-violet-600/15 via-indigo-500/10 to-transparent px-5 py-5 sm:px-7">
        <div className="flex items-start justify-between gap-4">
          <div className="min-w-0"><p className="mb-1 text-xs font-semibold uppercase tracking-[0.16em] text-violet-300">AI Content Workspace</p><h2 id="ai-result-title" className="truncate text-xl font-semibold text-white">{title}</h2><p className="mt-1 text-sm text-slate-400">{operationLabel(payload.operation)}</p></div>
          <button type="button" onClick={onClose} aria-label="Close result workspace" className="rounded-lg border border-white/10 p-2 text-slate-300 hover:bg-white/10 hover:text-white"><X size={18}/></button>
        </div>
        {ancestors.length > 0 && <div className="mt-4 flex flex-wrap items-center gap-1.5 text-xs text-slate-500" aria-label="Refinement history"><span>History:</span>{ancestors.map(parent => <span key={parent.id} className="flex items-center gap-1.5"><button type="button" className="max-w-40 truncate text-violet-300 hover:text-violet-200" onClick={() => onSelectJob?.(parent)}>{getAiPayload(parent).title || "AI Content"}</button><span aria-hidden="true">›</span></span>)}<span className="max-w-40 truncate text-slate-300">{title}</span></div>}
        <nav className="mt-5 flex flex-wrap gap-2" aria-label="Result actions">
          <button type="button" onClick={() => setMode("preview")} className={`rounded-lg px-3 py-2 text-xs font-semibold transition ${mode === "preview" ? "bg-violet-600 text-white" : "border border-white/10 text-slate-300 hover:bg-white/5"}`}>Preview Content</button>
          <button type="button" onClick={() => copy(output)} disabled={!output} className="inline-flex items-center gap-1.5 rounded-lg border border-white/10 px-3 py-2 text-xs font-semibold text-slate-300 hover:bg-white/5 disabled:opacity-40"><Clipboard size={14}/>Copy</button>
          <button type="button" onClick={() => { setMode("refine"); setSubmitError(""); }} disabled={!output || !completed} className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-xs font-semibold transition disabled:opacity-40 ${mode === "refine" ? "bg-violet-600 text-white" : "border border-white/10 text-slate-300 hover:bg-white/5"}`}><WandSparkles size={14}/>Refine</button>
          <button type="button" onClick={() => setMode("compare")} className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-xs font-semibold transition ${mode === "compare" ? "bg-violet-600 text-white" : "border border-white/10 text-slate-300 hover:bg-white/5"}`}><Columns2 size={14}/>Compare</button>
        </nav>
      </header>

      {notice && <div role="status" className={`mx-5 mt-4 rounded-lg border px-3 py-2 text-sm sm:mx-7 ${notice.type === "success" ? "border-green-500/20 bg-green-500/10 text-green-300" : "border-red-500/20 bg-red-500/10 text-red-300"}`}>{notice.message}</div>}

      <div className="min-h-0 flex-1 overflow-y-auto px-5 py-5 sm:px-7">
        {!completed && <div role="status" className="rounded-xl border border-yellow-500/20 bg-yellow-500/5 p-4 text-sm text-yellow-200">{job?.status?.toUpperCase() === "FAILED" ? job.failureReason || "This job failed before producing a result." : "This job has not completed yet."}</div>}
        {completed && !output.trim() && <div className="rounded-xl border border-white/10 bg-white/[0.03] p-5 text-sm text-slate-400">This job completed without a generated result.</div>}

        {completed && output.trim() && mode === "preview" && <section aria-label="Generated content" className="space-y-4"><div className="flex items-center justify-between gap-3"><h3 className="text-sm font-semibold text-slate-200">Generated content</h3><span className="rounded-full border border-violet-400/20 bg-violet-500/10 px-2.5 py-1 text-[10px] font-medium uppercase tracking-wide text-violet-300">{isJson ? "JSON" : operationLabel(payload.operation)}</span></div><ContentView value={output} json={isJson}/></section>}

        {completed && output.trim() && mode === "compare" && <div className="grid grid-cols-1 gap-4 lg:grid-cols-2"><section className="min-w-0 rounded-xl border border-white/10 bg-white/[0.02] p-4"><div className="mb-3 flex items-center justify-between gap-2"><h3 className="text-sm font-semibold text-slate-200">Input</h3><button type="button" onClick={() => copy(input)} disabled={!input} className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs text-violet-300 hover:bg-violet-500/10 disabled:opacity-40"><Clipboard size={13}/>Copy</button></div><div className="max-h-[65vh] overflow-y-auto pr-1"><ContentView value={input} json={isJson}/></div></section><section className="min-w-0 rounded-xl border border-violet-400/20 bg-violet-500/[0.03] p-4"><div className="mb-3 flex items-center justify-between gap-2"><h3 className="text-sm font-semibold text-slate-200">Generated Output</h3><button type="button" onClick={() => copy(output)} className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs text-violet-300 hover:bg-violet-500/10"><Clipboard size={13}/>Copy</button></div><div className="max-h-[65vh] overflow-y-auto pr-1"><ContentView value={output} json={isJson}/></div></section></div>}

        {completed && output.trim() && mode === "refine" && <div className="space-y-5"><section className="rounded-xl border border-white/10 bg-white/[0.02] p-4"><div className="mb-3 flex items-center justify-between gap-3"><h3 className="text-sm font-semibold text-slate-200">Source content</h3><button type="button" onClick={() => copy(output)} className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs text-violet-300 hover:bg-violet-500/10"><Clipboard size={13}/>Copy</button></div><div className="max-h-64 overflow-y-auto pr-1"><ContentView value={output} json={isJson}/></div></section>
          {queuedId ? <div role="status" className="rounded-xl border border-green-500/20 bg-green-500/10 p-4 text-sm text-green-200"><div className="flex items-center gap-2 font-semibold"><Check size={16}/>Refinement added to Jobs</div><p className="mt-1 text-xs text-green-100/70">A new queued job was created. This result remains unchanged.</p></div> : <form onSubmit={refine} className="space-y-3"><div><label htmlFor="refinement-instruction" className="mb-2 block text-sm font-medium text-slate-200">Refinement instruction</label><textarea id="refinement-instruction" value={instruction} onChange={event => { setInstruction(event.target.value); setSubmitError(""); }} rows={4} maxLength={2000} placeholder="Make this more concise, professional, and engaging." className="w-full resize-y rounded-xl border border-white/10 bg-[#0b0e19] px-4 py-3 text-sm leading-6 text-white outline-none placeholder:text-slate-600 focus:border-violet-500"/><p className="mt-1 text-right text-[11px] text-slate-500">{instruction.length}/2000</p></div>{submitError && <p role="alert" className="rounded-lg border border-red-500/20 bg-red-500/10 p-3 text-sm text-red-300">{submitError}</p>}<button type="submit" disabled={submitting || !instruction.trim()} className="inline-flex items-center gap-2 rounded-lg bg-violet-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-violet-500 disabled:cursor-not-allowed disabled:opacity-50">{submitting ? <><LoaderCircle size={16} className="animate-spin"/>Queueing...</> : <><WandSparkles size={16}/>Create refinement job</>}</button></form>}
        </div>}
      </div>
    </aside>
  </div>;
}

export { ContentView };
