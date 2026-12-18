import { useState } from "react";
import { X, Sparkles, Plus } from "lucide-react";

const API_URL = "http://localhost:8081/api/jobs/ai-content";
const operations = [
  ["SUMMARIZATION", "Text Summarization"],
  ["KEY_POINT_EXTRACTION", "Key Point Extraction"],
  ["REWRITING", "Content Rewriting"],
  ["EXPANSION", "Content Expansion"],
  ["CLASSIFICATION", "Text Classification"],
  ["STRUCTURED_GENERATION", "Structured Content Generation"],
];

export default function AiContentTaskForm({ onClose, onTaskCreated }) {
  const [form, setForm] = useState({ title: "", operation: "SUMMARIZATION", inputText: "", summaryLength: "Medium", outputFormat: "Paragraph", tone: "Professional", desiredLength: "500 words", categories: "", structureInstructions: "" });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const update = (event) => setForm((current) => ({ ...current, [event.target.name]: event.target.name === "operation" && event.target.value === "STRUCTURED_GENERATION" ? "STRUCTURED_GENERATION" : event.target.value, ...(event.target.name === "operation" && event.target.value === "STRUCTURED_GENERATION" ? { outputFormat: "Markdown" } : {}) }));
  const op = form.operation;
  const inputClass = "w-full rounded-lg border border-white/10 bg-[#0e1019] px-4 py-3 text-sm text-white outline-none focus:border-indigo-500 placeholder:text-gray-600";
  const labelClass = "mb-2 block text-sm text-gray-300";
  const submit = async (event) => {
    event.preventDefault(); setError("");
    if (!form.title.trim()) return setError("Enter a task title.");
    if (!form.inputText.trim()) return setError("Enter the text or instructions to process.");
    if (op === "EXPANSION" && !form.desiredLength.trim()) return setError("Specify the desired content length.");
    setLoading(true);
    try {
      const response = await fetch(API_URL, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(form) });
      if (!response.ok) throw new Error((await response.text()) || "Unable to create AI Content task.");
      onTaskCreated?.(await response.json());
    } catch (e) { setError(e.message || "Unable to create AI Content task."); }
    finally { setLoading(false); }
  };

  return <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4">
    <form onSubmit={submit} className="max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-2xl border border-white/10 bg-[#151722] p-6 shadow-2xl">
      <div className="mb-6 flex items-start justify-between">
        <div><div className="mb-2 flex items-center gap-2 text-violet-400"><Sparkles size={18}/><span className="text-sm font-medium">RunForge Task Engine</span></div><h2 className="text-xl font-semibold text-white">AI Content</h2><p className="mt-1 text-sm text-gray-400">Configure a content task to add to the execution queue.</p></div>
        <button type="button" onClick={onClose} className="rounded-lg p-2 text-gray-400 hover:bg-white/10 hover:text-white" aria-label="Close"><X size={20}/></button>
      </div>
      <div className="space-y-4">
        <div><label className={labelClass}>Task title</label><input name="title" value={form.title} onChange={update} maxLength={120} placeholder="e.g. Summarize quarterly report" className={inputClass}/></div>
        <div><label className={labelClass}>Operation</label><select name="operation" value={op} onChange={update} className={inputClass}>{operations.map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></div>
        <div><label className={labelClass}>{op === "STRUCTURED_GENERATION" ? "Input or generation instructions" : "Input text"}</label><textarea name="inputText" value={form.inputText} onChange={update} rows={7} placeholder="Paste the text or describe the content to generate..." className={`${inputClass} resize-y leading-6`}/></div>
        {op === "SUMMARIZATION" && <div className="grid gap-4 sm:grid-cols-2"><div><label className={labelClass}>Summary length</label><select name="summaryLength" value={form.summaryLength} onChange={update} className={inputClass}>{["Short", "Medium", "Detailed"].map(x => <option key={x}>{x}</option>)}</select></div><div><label className={labelClass}>Output format</label><select name="outputFormat" value={form.outputFormat} onChange={update} className={inputClass}><option>Paragraph</option><option>Bullet Points</option></select></div></div>}
        {op === "REWRITING" && <div><label className={labelClass}>Tone</label><select name="tone" value={form.tone} onChange={update} className={inputClass}>{["Professional", "Formal", "Simple", "Friendly"].map(x => <option key={x}>{x}</option>)}</select></div>}
        {op === "EXPANSION" && <div><label className={labelClass}>Desired length</label><input name="desiredLength" value={form.desiredLength} onChange={update} placeholder="e.g. 800 words" className={inputClass}/></div>}
        {op === "CLASSIFICATION" && <div><label className={labelClass}>Categories (optional)</label><textarea name="categories" value={form.categories} onChange={update} rows={2} placeholder="Enter comma-separated categories, or leave blank to let AI choose suitable categories." className={`${inputClass} resize-y`}/><p className="mt-1 text-xs text-gray-500">Blank input uses suitable categories based on the text.</p></div>}
        {op === "STRUCTURED_GENERATION" && <><div><label className={labelClass}>Output format</label><select name="outputFormat" value={form.outputFormat} onChange={update} className={inputClass}><option>JSON</option><option>Markdown</option><option>Plain Text</option></select></div><div><label className={labelClass}>Structure instructions (optional)</label><textarea name="structureInstructions" value={form.structureInstructions} onChange={update} rows={2} placeholder="Describe the fields or structure you want..." className={`${inputClass} resize-y`}/></div></>}
        {error && <p role="alert" className="text-sm text-red-400">{error}</p>}
        <div className="flex justify-end gap-3 pt-2"><button type="button" onClick={onClose} className="rounded-lg border border-white/10 px-4 py-2.5 text-sm text-gray-300 hover:bg-white/5">Cancel</button><button type="submit" disabled={loading} className="flex items-center gap-2 rounded-lg bg-violet-600 px-5 py-2.5 text-sm font-medium text-white hover:bg-violet-500 disabled:opacity-50"><Plus size={16}/>{loading ? "Adding..." : "Add Task"}</button></div>
      </div>
    </form>
  </div>;
}
