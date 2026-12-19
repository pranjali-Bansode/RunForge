import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  Activity, ArrowLeft, ArrowRight, CalendarClock,
  Check, CircleAlert, Clock3, Eye, FileClock, LoaderCircle,
  Mail, Pencil, Play, Plus, Presentation, RefreshCw, Search, Sparkles,
  Pause, Trash2, X,
} from "lucide-react";
import {
  createSchedule, disableSchedule, getLinkedJob, getSchedule, getScheduleRuns,
  listSchedules, pauseSchedule, resumeSchedule, updateSchedule,
} from "../api/schedules";

const TASKS = {
  SEND_EMAIL: { label: "Email", Icon: Mail },
  AI_CONTENT: { label: "AI Content", Icon: Sparkles },
  GENERATE_PRESENTATION: { label: "Presentation", Icon: Presentation },
};
const STATUSES = ["ACTIVE", "PAUSED", "COMPLETED", "DISABLED"];
const OPERATIONS = ["SUMMARIZATION", "KEY_POINT_EXTRACTION", "REWRITING", "EXPANSION", "CLASSIFICATION", "STRUCTURED_GENERATION"];
const PRESENTATION_TYPES = ["TECHNICAL", "BUSINESS", "EDUCATIONAL", "PITCH_DECK", "PROJECT", "OTHER"];
const DESIGN_FAMILIES = ["FUTURISTIC_TECH", "CORPORATE", "MINIMAL", "ACADEMIC", "CREATIVE", "CYBERSECURITY", "SCIENTIFIC"];
const inputClass = "w-full rounded-xl border border-[#303550] bg-[#0D1120] px-3.5 py-2.5 text-sm text-slate-100 outline-none transition placeholder:text-slate-600 focus:border-violet-500 focus:ring-2 focus:ring-violet-500/15";
const labelClass = "mb-1.5 block text-xs font-medium text-slate-300";
const panelClass = "rounded-2xl border border-[#2D324E] bg-[#171B2E]";

function getTimeZones() {
  const supported = typeof Intl.supportedValuesOf === "function" ? Intl.supportedValuesOf("timeZone") : [];
  return [...new Set(["Asia/Kolkata", "UTC", "America/New_York", "Europe/London", ...supported])].sort((a, b) => a.localeCompare(b));
}
const TIME_ZONES = getTimeZones();

function zonedParts(date, timeZone) {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone, year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit", hourCycle: "h23",
  }).formatToParts(date);
  return Object.fromEntries(parts.filter(part => part.type !== "literal").map(part => [part.type, part.value]));
}

function dateTimeInZone(date, timeZone) {
  if (!date) return { date: "", time: "" };
  const p = zonedParts(new Date(date), timeZone);
  return { date: `${p.year}-${p.month}-${p.day}`, time: `${p.hour}:${p.minute}` };
}

// Converts wall-clock controls into the UTC Instant expected by ScheduleRequest.
// The backend remains authoritative for daylight-saving gaps and overlaps.
function localDateTimeToIso(dateValue, timeValue, timeZone) {
  const [year, month, day] = dateValue.split("-").map(Number);
  const [hour, minute] = timeValue.split(":").map(Number);
  const desired = Date.UTC(year, month - 1, day, hour, minute);
  let guess = desired;
  for (let attempt = 0; attempt < 4; attempt += 1) {
    const p = zonedParts(new Date(guess), timeZone);
    const represented = Date.UTC(Number(p.year), Number(p.month) - 1, Number(p.day), Number(p.hour), Number(p.minute));
    guess += desired - represented;
  }
  return new Date(guess).toISOString();
}

function soonInZone(timeZone) {
  return dateTimeInZone(new Date(Date.now() + 10 * 60_000), timeZone);
}

function getInitialForm(schedule) {
  const timezone = schedule?.timezone || "Asia/Kolkata";
  const onceParts = schedule?.scheduleKind === "ONCE" ? dateTimeInZone(schedule.firstRunAt, timezone) : soonInZone(timezone);
  const upcoming = soonInZone(timezone);
  const useUpcoming = !onceParts.date || (schedule?.firstRunAt && new Date(schedule.firstRunAt) <= new Date());
  const payload = schedule?.payload || {};
  return {
    name: schedule?.name || "", description: schedule?.description || "",
    taskType: schedule?.taskType || "SEND_EMAIL", timezone,
    scheduleKind: schedule?.scheduleKind || "ONCE", recurrence: schedule?.recurrence || "DAILY",
    date: useUpcoming ? upcoming.date : onceParts.date,
    time: useUpcoming ? upcoming.time : onceParts.time,
    runAtLocalTime: schedule?.runAtLocalTime || "09:00",
    minuteOfHour: schedule?.minuteOfHour ?? 0,
    dayOfWeek: schedule?.dayOfWeek ?? 1,
    dayOfMonth: schedule?.dayOfMonth ?? 1,
    recipient: payload.recipient || "", subject: payload.subject || "", message: payload.message || "",
    title: payload.title || "", operation: payload.operation || "SUMMARIZATION", inputText: payload.inputText || "",
    summaryLength: payload.summaryLength || "Medium", outputFormat: payload.outputFormat || "Paragraph",
    tone: payload.tone || "Professional", desiredLength: payload.desiredLength || "500 words",
    categories: payload.categories || "", structureInstructions: payload.structureInstructions || "",
    presentationType: payload.presentationType || "TECHNICAL", slideCount: payload.slideCount ?? 8,
    designPreference: payload.designPreference || "FUTURISTIC_TECH", format: payload.format || "PPTX",
    instructions: payload.instructions || "",
  };
}

function buildPayload(form) {
  if (form.taskType === "SEND_EMAIL") {
    return { recipient: form.recipient.trim(), subject: form.subject.trim(), message: form.message.trim() };
  }
  if (form.taskType === "AI_CONTENT") {
    return {
      title: form.title.trim(), operation: form.operation, inputText: form.inputText.trim(),
      summaryLength: form.summaryLength, outputFormat: form.outputFormat, tone: form.tone,
      desiredLength: form.desiredLength, categories: form.categories,
      structureInstructions: form.structureInstructions,
    };
  }
  return {
    title: form.title.trim(), presentationType: form.presentationType,
    slideCount: Number(form.slideCount), designPreference: form.designPreference,
    format: form.format, instructions: form.instructions.trim(),
  };
}

function buildRequest(form) {
  return {
    name: form.name.trim(), description: form.description.trim() || null,
    taskType: form.taskType, payload: buildPayload(form),
    scheduleKind: form.scheduleKind,
    recurrence: form.scheduleKind === "RECURRING" ? form.recurrence : null,
    timezone: form.timezone,
    firstRunAt: form.scheduleKind === "ONCE" ? localDateTimeToIso(form.date, form.time, form.timezone) : null,
    runAtLocalTime: form.scheduleKind === "RECURRING" && form.recurrence !== "HOURLY" ? form.runAtLocalTime : null,
    minuteOfHour: form.scheduleKind === "RECURRING" && form.recurrence === "HOURLY" ? Number(form.minuteOfHour) : null,
    dayOfWeek: form.scheduleKind === "RECURRING" && form.recurrence === "WEEKLY" ? Number(form.dayOfWeek) : null,
    dayOfMonth: form.scheduleKind === "RECURRING" && form.recurrence === "MONTHLY" ? Number(form.dayOfMonth) : null,
  };
}

function validateForm(form) {
  if (!form.name.trim()) return "Enter a schedule name.";
  if (form.taskType === "SEND_EMAIL") {
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.recipient.trim())) return "Enter a valid recipient email address.";
    if (!form.subject.trim() || !form.message.trim()) return "Enter an email subject and message.";
  } else if (form.taskType === "AI_CONTENT") {
    if (!form.title.trim() || !form.inputText.trim()) return "Enter a title and input text.";
    if (form.operation === "EXPANSION" && !form.desiredLength.trim()) return "Specify the desired content length.";
    if (form.operation === "SUMMARIZATION" && !["Short", "Medium", "Detailed"].includes(form.summaryLength)) return "Choose a valid summary length.";
    if (form.operation === "SUMMARIZATION" && !["Paragraph", "Bullet Points"].includes(form.outputFormat)) return "Choose a valid output format.";
    if (form.operation === "REWRITING" && !["Professional", "Formal", "Simple", "Friendly"].includes(form.tone)) return "Choose a valid rewriting tone.";
    if (form.operation === "STRUCTURED_GENERATION" && !["JSON", "Markdown", "Plain Text"].includes(form.outputFormat)) return "Choose a valid structured output format.";
  } else {
    if (!form.title.trim() || !form.instructions.trim()) return "Enter a presentation title and instructions.";
    if (!Number.isInteger(Number(form.slideCount)) || Number(form.slideCount) < 3 || Number(form.slideCount) > 30) return "Slide count must be between 3 and 30.";
  }
  if (form.scheduleKind === "ONCE") {
    if (!form.date || !form.time) return "Choose a date and time.";
    try {
      if (new Date(localDateTimeToIso(form.date, form.time, form.timezone)) <= new Date()) return "Choose a future execution time.";
    } catch { return "Choose a valid date, time, and timezone."; }
  }
  return "";
}

function scheduleSummary(form) {
  if (form.scheduleKind === "ONCE") return `Once on ${form.date || "date"} at ${form.time || "time"} (${form.timezone}).`;
  if (form.recurrence === "HOURLY") return `Hourly, at minute ${String(form.minuteOfHour).padStart(2, "0")} (${form.timezone}).`;
  if (form.recurrence === "DAILY") return `Every day at ${form.runAtLocalTime} (${form.timezone}).`;
  if (form.recurrence === "WEEKLY") {
    const weekday = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"][Number(form.dayOfWeek) - 1];
    return `Every ${weekday} at ${form.runAtLocalTime} (${form.timezone}).`;
  }
  return `Monthly on day ${form.dayOfMonth} (last valid day in shorter months) at ${form.runAtLocalTime} (${form.timezone}).`;
}

function formatDate(value, timezone) {
  if (!value) return "—";
  try { return new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short", timeZone: timezone || "Asia/Kolkata" }).format(new Date(value)); }
  catch { return new Date(value).toLocaleString(); }
}

function errorMessage(error) { return error?.message || "Something went wrong. Please try again."; }

function StatusBadge({ status }) {
  const classes = {
    ACTIVE: "border-green-500/20 bg-green-500/10 text-green-300",
    PAUSED: "border-amber-500/20 bg-amber-500/10 text-amber-300",
    COMPLETED: "border-blue-500/20 bg-blue-500/10 text-blue-300",
    DISABLED: "border-slate-500/20 bg-slate-500/10 text-slate-400",
  };
  return <span className={`inline-flex rounded-full border px-2.5 py-1 text-[11px] font-semibold ${classes[status] || classes.DISABLED}`}>{status?.toLowerCase()}</span>;
}

function StatCard({ label, value, icon: Icon, tint }) {
  return <div className={`${panelClass} min-h-[118px] p-4 sm:p-5`}>
    <div className="flex items-center justify-between gap-3"><span className="text-sm text-slate-400">{label}</span><Icon size={18} className={tint}/></div>
    <p className="mt-5 text-3xl font-semibold tracking-tight text-[var(--rf-text-primary)]">{value}</p>
  </div>;
}

function Field({ label, children, className = "" }) { return <div className={className}><label className={labelClass}>{label}</label>{children}</div>; }

function ScheduleFormModal({ schedule, onClose, onSave }) {
  const [form, setForm] = useState(() => getInitialForm(schedule));
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  const set = (name, value) => setForm(current => ({ ...current, [name]: value }));

  const submit = async event => {
    event.preventDefault();
    const validation = validateForm(form);
    if (validation) { setError(validation); return; }
    setSaving(true); setError("");
    try { await onSave(buildRequest(form)); }
    catch (e) { setError(errorMessage(e)); }
    finally { setSaving(false); }
  };

  const operation = form.operation;
  return <div className="fixed inset-0 z-[80] flex items-center justify-center bg-black/70 p-3 backdrop-blur-sm" onMouseDown={event => { if (event.target === event.currentTarget && !saving) onClose(); }}>
    <section role="dialog" aria-modal="true" aria-labelledby="schedule-form-title" className="max-h-[94vh] w-full max-w-3xl overflow-y-auto rounded-2xl border border-[#343957] bg-[#111426] shadow-2xl shadow-black/50">
      <div className="sticky top-0 z-10 flex items-center justify-between border-b border-[#292D49] bg-[#111426] px-5 py-4 sm:px-7">
        <div><p className="text-xs font-semibold uppercase tracking-[0.18em] text-violet-300">RunForge scheduler</p><h2 id="schedule-form-title" className="mt-1 text-xl font-semibold text-white">{schedule ? "Edit schedule" : "Create schedule"}</h2></div>
        <button type="button" onClick={onClose} disabled={saving} aria-label="Close" className="rounded-lg p-2 text-slate-400 hover:bg-white/5 hover:text-white"><X size={18}/></button>
      </div>
      <form onSubmit={submit} className="space-y-6 px-5 py-5 sm:px-7 sm:py-6">
        <section className="space-y-4">
          <h3 className="text-sm font-semibold text-slate-100">Basic information</h3>
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Schedule name"><input className={inputClass} maxLength={160} value={form.name} onChange={e=>set("name",e.target.value)} placeholder="e.g. Weekly product digest" required/></Field>
            <Field label="Description"><input className={inputClass} maxLength={2000} value={form.description} onChange={e=>set("description",e.target.value)} placeholder="Optional note for your team"/></Field>
          </div>
        </section>

        <section className="space-y-4 border-t border-[#292D49] pt-5">
          <h3 className="text-sm font-semibold text-slate-100">Task selection</h3>
          <div className="grid gap-3 sm:grid-cols-3">
            {Object.entries(TASKS).map(([value,{label,Icon}])=><button key={value} type="button" onClick={()=>set("taskType",value)} className={`flex items-center gap-3 rounded-xl border p-3 text-left transition ${form.taskType===value?"border-violet-500/70 bg-violet-500/10 text-white":"border-[#303550] bg-[#0f1323] text-slate-400 hover:border-slate-500"}`}><Icon size={18} className={form.taskType===value?"text-violet-300":""}/><span className="text-sm font-medium">{label}</span>{form.taskType===value&&<Check size={15} className="ml-auto text-violet-300"/>}</button>)}
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            {form.taskType === "SEND_EMAIL" && <>
              <Field label="Recipient"><input className={inputClass} type="email" autoComplete="email" value={form.recipient} onChange={e=>set("recipient",e.target.value)} placeholder="name@example.com" required/></Field>
              <Field label="Subject"><input className={inputClass} value={form.subject} onChange={e=>set("subject",e.target.value)} required/></Field>
              <Field label="Message" className="sm:col-span-2"><textarea className={`${inputClass} min-h-28 resize-y`} value={form.message} onChange={e=>set("message",e.target.value)} required/></Field>
            </>}
            {form.taskType === "AI_CONTENT" && <>
              <Field label="Title"><input className={inputClass} value={form.title} onChange={e=>set("title",e.target.value)} required/></Field>
              <Field label="Operation"><select className={inputClass} value={operation} onChange={e=>set("operation",e.target.value)}>{OPERATIONS.map(item=><option key={item} value={item}>{item.replaceAll("_"," ")}</option>)}</select></Field>
              <Field label="Input text" className="sm:col-span-2"><textarea className={`${inputClass} min-h-28 resize-y`} value={form.inputText} onChange={e=>set("inputText",e.target.value)} required/></Field>
              {operation === "SUMMARIZATION" && <>
                <Field label="Summary length"><select className={inputClass} value={form.summaryLength} onChange={e=>set("summaryLength",e.target.value)}>{["Short","Medium","Detailed"].map(v=><option key={v}>{v}</option>)}</select></Field>
                <Field label="Output format"><select className={inputClass} value={form.outputFormat} onChange={e=>set("outputFormat",e.target.value)}>{["Paragraph","Bullet Points"].map(v=><option key={v}>{v}</option>)}</select></Field>
              </>}
              {operation === "REWRITING" && <Field label="Tone"><select className={inputClass} value={form.tone} onChange={e=>set("tone",e.target.value)}>{["Professional","Formal","Simple","Friendly"].map(v=><option key={v}>{v}</option>)}</select></Field>}
              {operation === "EXPANSION" && <Field label="Desired length"><input className={inputClass} value={form.desiredLength} onChange={e=>set("desiredLength",e.target.value)} required/></Field>}
              {operation === "CLASSIFICATION" && <Field label="Categories (optional)" className="sm:col-span-2"><input className={inputClass} value={form.categories} onChange={e=>set("categories",e.target.value)} placeholder="Comma-separated categories"/></Field>}
              {operation === "STRUCTURED_GENERATION" && <>
                <Field label="Output format"><select className={inputClass} value={form.outputFormat === "Paragraph" ? "Markdown" : form.outputFormat} onChange={e=>set("outputFormat",e.target.value)}>{["JSON","Markdown","Plain Text"].map(v=><option key={v}>{v}</option>)}</select></Field>
                <Field label="Structure instructions (optional)"><input className={inputClass} value={form.structureInstructions} onChange={e=>set("structureInstructions",e.target.value)}/></Field>
              </>}
            </>}
            {form.taskType === "GENERATE_PRESENTATION" && <>
              <Field label="Title"><input className={inputClass} value={form.title} onChange={e=>set("title",e.target.value)} required/></Field>
              <Field label="Presentation type"><select className={inputClass} value={form.presentationType} onChange={e=>set("presentationType",e.target.value)}>{PRESENTATION_TYPES.map(v=><option key={v}>{v.replaceAll("_"," ")}</option>)}</select></Field>
              <Field label="Slide count (3–30)"><input className={inputClass} type="number" min="3" max="30" value={form.slideCount} onChange={e=>set("slideCount",e.target.value)} required/></Field>
              <Field label="Design preference"><select className={inputClass} value={form.designPreference} onChange={e=>set("designPreference",e.target.value)}>{DESIGN_FAMILIES.map(v=><option key={v}>{v}</option>)}</select></Field>
              <Field label="Format"><select className={inputClass} value={form.format} onChange={e=>set("format",e.target.value)}><option value="PPTX">PPTX</option></select></Field>
              <Field label="Instructions" className="sm:col-span-2"><textarea className={`${inputClass} min-h-24 resize-y`} value={form.instructions} onChange={e=>set("instructions",e.target.value)} required/></Field>
            </>}
          </div>
        </section>

        <section className="space-y-4 border-t border-[#292D49] pt-5">
          <h3 className="text-sm font-semibold text-slate-100">Schedule configuration</h3>
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Schedule type"><select className={inputClass} value={form.scheduleKind} onChange={e=>set("scheduleKind",e.target.value)}><option value="ONCE">One-time</option><option value="RECURRING">Recurring</option></select></Field>
            {form.scheduleKind === "RECURRING" && <Field label="Frequency"><select className={inputClass} value={form.recurrence} onChange={e=>set("recurrence",e.target.value)}>{["HOURLY","DAILY","WEEKLY","MONTHLY"].map(v=><option key={v} value={v}>{v[0]+v.slice(1).toLowerCase()}</option>)}</select></Field>}
            {form.scheduleKind === "ONCE" && <>
              <Field label="Execution date"><input className={inputClass} type="date" value={form.date} onChange={e=>set("date",e.target.value)} required/></Field>
              <Field label="Execution time"><input className={inputClass} type="time" value={form.time} onChange={e=>set("time",e.target.value)} required/></Field>
            </>}
            {form.scheduleKind === "RECURRING" && form.recurrence === "HOURLY" && <Field label="Minute of hour"><select className={inputClass} value={form.minuteOfHour} onChange={e=>set("minuteOfHour",e.target.value)}>{Array.from({length:60},(_,i)=><option key={i} value={i}>{String(i).padStart(2,"0")}</option>)}</select></Field>}
            {form.scheduleKind === "RECURRING" && form.recurrence !== "HOURLY" && <Field label="Local execution time"><input className={inputClass} type="time" value={form.runAtLocalTime} onChange={e=>set("runAtLocalTime",e.target.value)} required/></Field>}
            {form.scheduleKind === "RECURRING" && form.recurrence === "WEEKLY" && <Field label="Weekday"><select className={inputClass} value={form.dayOfWeek} onChange={e=>set("dayOfWeek",e.target.value)}>{["Monday","Tuesday","Wednesday","Thursday","Friday","Saturday","Sunday"].map((v,i)=><option key={v} value={i+1}>{v}</option>)}</select></Field>}
            {form.scheduleKind === "RECURRING" && form.recurrence === "MONTHLY" && <Field label="Day of month"><select className={inputClass} value={form.dayOfMonth} onChange={e=>set("dayOfMonth",e.target.value)}>{Array.from({length:31},(_,i)=><option key={i+1} value={i+1}>{i+1}{i===30?" (last day in shorter months)":""}</option>)}</select></Field>}
            <Field label="Timezone" className={form.scheduleKind === "ONCE" ? "sm:col-span-2" : "sm:col-span-2"}><select className={inputClass} value={form.timezone} onChange={e=>set("timezone",e.target.value)}>{TIME_ZONES.map(zone=><option key={zone}>{zone}</option>)}</select></Field>
          </div>
          <div className="rounded-xl border border-violet-400/15 bg-violet-500/[0.06] p-3.5"><p className="flex items-center gap-2 text-xs font-semibold text-violet-200"><CalendarClock size={15}/>Schedule summary</p><p className="mt-1.5 text-sm text-slate-300">{scheduleSummary(form)}</p></div>
        </section>
        {error && <p role="alert" className="rounded-lg border border-red-500/20 bg-red-500/10 p-3 text-sm text-red-300">{error}</p>}
        <div className="flex flex-col-reverse gap-2 border-t border-[#292D49] pt-4 sm:flex-row sm:justify-end"><button type="button" disabled={saving} onClick={onClose} className="rounded-xl border border-[#343957] px-4 py-2.5 text-sm text-slate-300 hover:bg-white/[0.04] disabled:opacity-50">Cancel</button><button type="submit" disabled={saving} className="inline-flex items-center justify-center gap-2 rounded-xl bg-violet-600 px-5 py-2.5 text-sm font-semibold text-white transition hover:bg-violet-500 disabled:cursor-not-allowed disabled:opacity-60">{saving?<LoaderCircle size={16} className="animate-spin"/>:<Check size={16}/>} {saving?"Saving…":schedule?"Save changes":"Create schedule"}</button></div>
      </form>
    </section>
  </div>;
}

function StatSkeleton() { return <div className={`${panelClass} h-[118px] animate-pulse p-5`}><div className="h-3 w-28 rounded bg-white/5"/><div className="mt-7 h-7 w-12 rounded bg-white/5"/></div>; }

function HistoryDialog({ schedule, onClose, onOpenJob }) {
  const [page, setPage] = useState(0);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const load = useCallback(async () => {
    setLoading(true); setError("");
    try {
      const result=await getScheduleRuns(schedule.id,page,20);
      const items=Array.isArray(result?.content)?result.content:[];
      const enriched=await Promise.all(items.map(async run=>{
        if(!run.jobId||run.jobStatus!=="FAILED")return run;
        try{return {...run,jobFailureReason:(await getLinkedJob(run.jobId)).failureReason};}
        catch{return run;}
      }));
      setData({...result,content:enriched});
    }
    catch(e) { setError(errorMessage(e)); }
    finally { setLoading(false); }
  },[schedule.id,page]);
  useEffect(()=>{const id=window.setTimeout(()=>{void load();},0);return()=>window.clearTimeout(id);},[load]);
  useEffect(()=>{const id=window.setInterval(load,5000);return()=>window.clearInterval(id);},[load]);
  const runs=Array.isArray(data?.content)?data.content:[];
  return <div className="fixed inset-0 z-[85] flex items-center justify-center bg-black/70 p-3 backdrop-blur-sm" onMouseDown={event=>{if(event.target===event.currentTarget)onClose();}}>
    <section role="dialog" aria-modal="true" aria-labelledby="history-title" className="max-h-[90vh] w-full max-w-4xl overflow-hidden rounded-2xl border border-[#343957] bg-[#111426] shadow-2xl shadow-black/50">
      <header className="flex items-start justify-between border-b border-[#292D49] px-5 py-4 sm:px-6"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-violet-300">Schedule details</p><h2 id="history-title" className="mt-1 text-xl font-semibold text-white">{schedule.name}</h2><p className="mt-1 text-xs text-slate-400">{TASKS[schedule.taskType]?.label || schedule.taskType} · {schedule.scheduleKind === "ONCE" ? "One-time" : `${schedule.recurrence?.toLowerCase()} recurrence`}</p></div><button onClick={onClose} aria-label="Close history" className="rounded-lg p-2 text-slate-400 hover:bg-white/5 hover:text-white"><X size={18}/></button></header>
      <div className="max-h-[calc(90vh-80px)] overflow-y-auto p-5 sm:p-6">
        <div className="mb-5 grid gap-3 sm:grid-cols-3"><div className="rounded-xl border border-[#292D49] bg-[#0D1120] p-3"><p className="text-[11px] text-slate-500">Status</p><div className="mt-2"><StatusBadge status={schedule.status}/></div></div><div className="rounded-xl border border-[#292D49] bg-[#0D1120] p-3"><p className="text-[11px] text-slate-500">Next run</p><p className="mt-2 text-sm text-slate-200">{formatDate(schedule.nextRunAt,schedule.timezone)}</p></div><div className="rounded-xl border border-[#292D49] bg-[#0D1120] p-3"><p className="text-[11px] text-slate-500">Timezone</p><p className="mt-2 text-sm text-slate-200">{schedule.timezone}</p></div></div>
        <div className="mb-3 flex items-center gap-2"><FileClock size={16} className="text-violet-300"/><h3 className="text-sm font-semibold text-slate-100">Execution history</h3></div>
        {error&&<p role="alert" className="mb-3 rounded-lg border border-red-500/20 bg-red-500/10 p-3 text-sm text-red-300">{error}</p>}
        {loading&&!data?<div className="space-y-2">{[0,1,2].map(i=><div key={i} className="h-16 animate-pulse rounded-xl bg-white/[0.04]"/>)}</div>:runs.length===0?<div className="rounded-xl border border-dashed border-[#343957] py-10 text-center"><Clock3 size={24} className="mx-auto text-slate-600"/><p className="mt-2 text-sm font-medium text-slate-300">No executions yet</p><p className="mt-1 text-xs text-slate-500">Completed and upcoming runs will appear here.</p></div>:<div className="space-y-2">{runs.map(run=><article key={run.id} className="grid gap-3 rounded-xl border border-[#292D49] bg-[#0D1120] p-3 sm:grid-cols-[1fr_1fr_1.2fr_auto] sm:items-center"><div><p className="text-[10px] uppercase tracking-wide text-slate-500">Scheduled for</p><p className="mt-1 text-xs text-slate-200">{formatDate(run.scheduledOccurrence,schedule.timezone)}</p></div><div><p className="text-[10px] uppercase tracking-wide text-slate-500">Enqueued</p><p className="mt-1 text-xs text-slate-300">{formatDate(run.enqueuedAt,schedule.timezone)}</p></div><div><p className="text-[10px] uppercase tracking-wide text-slate-500">Job</p>{run.jobId?<button onClick={()=>onOpenJob(run.jobId)} className="mt-1 inline-flex items-center gap-1 text-left text-xs font-medium text-violet-300 hover:text-violet-200"><span className="max-w-52 truncate">{run.jobId}</span><ArrowRight size={13}/></button>:<p className="mt-1 text-xs text-slate-500">No job linked</p>}</div><div className="flex flex-wrap gap-1.5"><span className="rounded-full border border-[#343957] px-2 py-1 text-[10px] font-semibold text-slate-300">{run.jobStatus || run.status}</span>{run.status==="ERROR"&&<span className="text-[10px] text-red-300">Scheduler error</span>}</div>{(run.errorReason||run.jobFailureReason||(run.jobId&&run.jobStatus==="FAILED"))&&<p className="sm:col-span-4 rounded-lg bg-red-500/[0.06] px-3 py-2 text-xs text-red-300">{run.errorReason||run.jobFailureReason||"Linked job failed."}</p>}</article>)}</div>}
        <div className="mt-4 flex items-center justify-between border-t border-[#292D49] pt-4"><p className="text-xs text-slate-500">{data?.totalElements ?? 0} total executions</p><div className="flex items-center gap-2"><button type="button" onClick={()=>setPage(value=>Math.max(0,value-1))} disabled={page<=0||loading} className="rounded-lg border border-[#343957] p-2 text-slate-300 hover:bg-white/5 disabled:opacity-40" aria-label="Previous history page"><ArrowLeft size={15}/></button><span className="text-xs text-slate-500">{page+1} / {Math.max(1,data?.totalPages||1)}</span><button type="button" onClick={()=>setPage(value=>value+1)} disabled={loading||page+1>=(data?.totalPages||1)} className="rounded-lg border border-[#343957] p-2 text-slate-300 hover:bg-white/5 disabled:opacity-40" aria-label="Next history page"><ArrowRight size={15}/></button></div></div>
      </div>
    </section>
  </div>;
}

export default function Schedulers({ onOpenJob }) {
  const [schedules,setSchedules]=useState([]);
  const [failedExecutions,setFailedExecutions]=useState(0);
  const [loading,setLoading]=useState(true);
  const [refreshing,setRefreshing]=useState(false);
  const [error,setError]=useState("");
  const [notice,setNotice]=useState(null);
  const [query,setQuery]=useState("");
  const [statusFilter,setStatusFilter]=useState("ALL");
  const [typeFilter,setTypeFilter]=useState("ALL");
  const [sortOrder,setSortOrder]=useState("EARLIEST");
  const [editing,setEditing]=useState(null);
  const [showCreate,setShowCreate]=useState(false);
  const [historySchedule,setHistorySchedule]=useState(null);
  const [busyId,setBusyId]=useState(null);
  const loaded=useRef(false);
  const fetching=useRef(false);

  const refresh=useCallback(async (quiet=false)=>{
    if(fetching.current)return;
    fetching.current=true;
    if(!loaded.current)setLoading(true);else if(!quiet)setRefreshing(true);
    setError("");
    try{
      const data=await listSchedules();
      const rows=Array.isArray(data)?data:[];
      setSchedules(rows);
      const pages=await Promise.all(rows.map(async schedule=>{
        const first=await getScheduleRuns(schedule.id,0,100);
        const content=Array.isArray(first?.content)?first.content:[];
        const rest=await Promise.all(Array.from({length:Math.max(0,(first?.totalPages||1)-1)},(_,i)=>getScheduleRuns(schedule.id,i+1,100)));
        return [...content,...rest.flatMap(result=>Array.isArray(result?.content)?result.content:[])];
      }));
      setFailedExecutions(pages.flat().filter(run=>run.jobStatus==="FAILED").length);
      loaded.current=true;
    }catch(e){setError(errorMessage(e));}
    finally{setLoading(false);setRefreshing(false);fetching.current=false;}
  },[]);

  useEffect(()=>{const initialId=window.setTimeout(()=>{void refresh();},0);const id=window.setInterval(()=>refresh(true),15000);return()=>{window.clearTimeout(initialId);window.clearInterval(id);};},[refresh]);
  useEffect(()=>{if(!notice)return;const id=window.setTimeout(()=>setNotice(null),3500);return()=>window.clearTimeout(id);},[notice]);

  const stats=useMemo(()=>({total:schedules.length,active:schedules.filter(s=>s.status==="ACTIVE").length,paused:schedules.filter(s=>s.status==="PAUSED").length,failed:failedExecutions}),[schedules,failedExecutions]);
  const visibleSchedules=useMemo(()=>schedules.filter(schedule=>{
    const haystack=`${schedule.name} ${schedule.description||""} ${TASKS[schedule.taskType]?.label||schedule.taskType}`.toLowerCase();
    return (!query||haystack.includes(query.toLowerCase()))&&(statusFilter==="ALL"||schedule.status===statusFilter)&&(typeFilter==="ALL"||schedule.taskType===typeFilter);
  }).sort((a,b)=>{
    if(sortOrder==="NAME")return a.name.localeCompare(b.name);
    const aTime=a.nextRunAt?new Date(a.nextRunAt).getTime():Infinity;
    const bTime=b.nextRunAt?new Date(b.nextRunAt).getTime():Infinity;
    return sortOrder==="LATEST"?bTime-aTime:aTime-bTime;
  }),[schedules,query,statusFilter,typeFilter,sortOrder]);

  const save=async request=>{
    if(editing){await updateSchedule(editing.id,request);setNotice({type:"success",text:"Schedule updated."});}
    else{await createSchedule(request);setNotice({type:"success",text:"Schedule created."});}
    setShowCreate(false);setEditing(null);await refresh(true);
  };
  const editSchedule=async schedule=>{
    setBusyId(schedule.id);
    try{const full=await getSchedule(schedule.id);setEditing(full);}
    catch(e){setNotice({type:"error",text:errorMessage(e)});}
    finally{setBusyId(null);}
  };
  const perform=async (schedule,action)=>{
    setBusyId(schedule.id);
    try{
      if(action==="pause")await pauseSchedule(schedule.id);
      if(action==="resume")await resumeSchedule(schedule.id);
      if(action==="disable"){
        if(!window.confirm(`Disable “${schedule.name}”? Its execution history will remain available.`))return;
        await disableSchedule(schedule.id);
      }
      setNotice({type:"success",text:action==="disable"?"Schedule disabled.":`Schedule ${action}d.`});
      await refresh(true);
      if(historySchedule?.id===schedule.id){const latest=await getSchedule(schedule.id);setHistorySchedule(latest);}
    }catch(e){setNotice({type:"error",text:errorMessage(e)});}
    finally{setBusyId(null);}
  };

  return <div className="space-y-5 sm:space-y-6">
    <section className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
      <div><div className="flex items-center gap-2 text-violet-300"><CalendarClock size={17}/><span className="text-xs font-semibold uppercase tracking-[0.18em]">Automation control</span></div><h1 className="mt-2 text-2xl font-bold tracking-tight text-white sm:text-3xl">Schedulers</h1><p className="mt-1.5 max-w-2xl text-sm text-slate-400">Manage recurring and one-time tasks. Scheduled runs enter the same RunForge job queue.</p></div>
      <button onClick={()=>setShowCreate(true)} className="inline-flex items-center justify-center gap-2 self-start rounded-xl bg-violet-600 px-4 py-2.5 text-sm font-semibold text-white shadow-lg shadow-violet-950/20 transition hover:bg-violet-500 sm:self-auto"><Plus size={17}/>Create schedule</button>
    </section>

    {loading?<section className="grid grid-cols-1 gap-3 min-[520px]:grid-cols-2 2xl:grid-cols-4">{[0,1,2,3].map(i=><StatSkeleton key={i}/>)}</section>:<section className="grid grid-cols-1 gap-3 min-[520px]:grid-cols-2 2xl:grid-cols-4"><StatCard label="Total Schedules" value={stats.total} icon={CalendarClock} tint="text-violet-300"/><StatCard label="Active Schedules" value={stats.active} icon={Activity} tint="text-green-300"/><StatCard label="Paused Schedules" value={stats.paused} icon={Pause} tint="text-amber-300"/><StatCard label="Failed Executions" value={stats.failed} icon={CircleAlert} tint="text-red-300"/></section>}

    {error&&<div role="alert" className="flex flex-col gap-3 rounded-xl border border-red-500/20 bg-red-500/[0.06] p-4 text-sm text-red-200 sm:flex-row sm:items-center sm:justify-between"><span>{error}</span><button onClick={()=>refresh()} className="inline-flex items-center gap-2 self-start rounded-lg border border-red-400/20 px-3 py-2 text-xs font-semibold hover:bg-red-500/10"><RefreshCw size={14}/>Retry</button></div>}

    <section className={`${panelClass} overflow-hidden`}>
      <header className="flex flex-col gap-4 border-b border-[#292D49] p-4 sm:p-5 lg:flex-row lg:items-center lg:justify-between">
        <div><h2 className="flex items-center gap-2 text-base font-semibold text-white"><CalendarClock size={17} className="text-violet-300"/>Schedule management</h2><p className="mt-1 text-xs text-slate-500">{visibleSchedules.length} of {schedules.length} schedules</p></div>
        <div className="grid grid-cols-1 gap-2 min-[480px]:grid-cols-2 lg:flex">
          <label className="relative min-[480px]:col-span-2 lg:w-56"><Search size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500"/><input aria-label="Search schedules" value={query} onChange={e=>setQuery(e.target.value)} placeholder="Search schedules…" className={`${inputClass} pl-9 py-2`}/></label>
          <select aria-label="Filter by status" value={statusFilter} onChange={e=>setStatusFilter(e.target.value)} className={`${inputClass} py-2 lg:w-36`}><option value="ALL">All statuses</option>{STATUSES.map(v=><option key={v}>{v}</option>)}</select>
          <select aria-label="Filter by task type" value={typeFilter} onChange={e=>setTypeFilter(e.target.value)} className={`${inputClass} py-2 lg:w-40`}><option value="ALL">All task types</option>{Object.entries(TASKS).map(([v,{label}])=><option key={v} value={v}>{label}</option>)}</select>
          <select aria-label="Sort schedules" value={sortOrder} onChange={e=>setSortOrder(e.target.value)} className={`${inputClass} py-2 lg:w-44`}><option value="EARLIEST">Next run: earliest</option><option value="LATEST">Next run: latest</option><option value="NAME">Name: A to Z</option></select>
          <button onClick={()=>refresh()} disabled={refreshing} className="inline-flex items-center justify-center gap-2 rounded-xl border border-[#343957] px-3 py-2 text-xs font-semibold text-slate-300 transition hover:bg-white/[0.04] disabled:opacity-50" aria-label="Refresh schedules"><RefreshCw size={14} className={refreshing?"animate-spin":""}/>Refresh</button>
        </div>
      </header>
      {loading?<div className="space-y-2 p-4">{[0,1,2,3].map(i=><div key={i} className="h-14 animate-pulse rounded-lg bg-white/[0.035]"/>)}</div>:visibleSchedules.length===0?<div className="px-5 py-16 text-center"><div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl border border-violet-400/15 bg-violet-500/[0.07]"><CalendarClock size={22} className="text-violet-300"/></div><h3 className="mt-4 text-sm font-semibold text-slate-200">{schedules.length===0?"No schedules yet":"No matching schedules"}</h3><p className="mx-auto mt-1 max-w-sm text-xs leading-5 text-slate-500">{schedules.length===0?"Create a one-time or recurring task and let the RunForge queue take it from there.":"Try changing the search or filters."}</p>{schedules.length===0&&<button onClick={()=>setShowCreate(true)} className="mt-4 inline-flex items-center gap-2 rounded-lg bg-violet-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-violet-500"><Plus size={14}/>Create schedule</button>}</div>:<div className="overflow-x-auto"><table className="w-full min-w-[900px] text-left text-sm"><thead className="bg-[#121629] text-[11px] uppercase tracking-wide text-slate-500"><tr><th className="px-5 py-3.5 font-semibold">Schedule name</th><th className="px-4 py-3.5 font-semibold">Task type</th><th className="px-4 py-3.5 font-semibold">Frequency</th><th className="px-4 py-3.5 font-semibold">Next run</th><th className="px-4 py-3.5 font-semibold">Last run</th><th className="px-4 py-3.5 font-semibold">Status</th><th className="px-4 py-3.5 font-semibold">Actions</th></tr></thead><tbody>{visibleSchedules.map(schedule=>{const task=TASKS[schedule.taskType]||{label:schedule.taskType,Icon:Activity};const Icon=task.Icon;return <tr key={schedule.id} className="border-t border-[#292D49] transition hover:bg-white/[0.018]"><td className="px-5 py-4"><p className="max-w-52 truncate font-medium text-slate-100" title={schedule.name}>{schedule.name}</p><p className="mt-1 max-w-56 truncate text-[11px] text-slate-500">{schedule.description||schedule.timezone}</p></td><td className="px-4 py-4"><span className="inline-flex items-center gap-2 text-xs text-slate-300"><Icon size={14} className="text-violet-300"/>{task.label}</span></td><td className="px-4 py-4 text-xs text-slate-300">{schedule.scheduleKind==="ONCE"?"One-time":schedule.recurrence?.toLowerCase()}</td><td className="px-4 py-4 text-xs text-slate-300">{formatDate(schedule.nextRunAt,schedule.timezone)}</td><td className="px-4 py-4 text-xs text-slate-400">{formatDate(schedule.lastRunAt,schedule.timezone)}</td><td className="px-4 py-4"><StatusBadge status={schedule.status}/></td><td className="px-4 py-4"><div className="flex items-center gap-1"><button title="View details and history" aria-label={`View history for ${schedule.name}`} onClick={()=>setHistorySchedule(schedule)} className="rounded-lg p-2 text-slate-400 hover:bg-violet-500/10 hover:text-violet-200"><Eye size={15}/></button><button title="Edit schedule" aria-label={`Edit ${schedule.name}`} onClick={()=>editSchedule(schedule)} disabled={busyId===schedule.id||schedule.status==="DISABLED"} className="rounded-lg p-2 text-slate-400 hover:bg-white/5 hover:text-white disabled:opacity-35"><Pencil size={15}/></button>{schedule.status==="ACTIVE"?<button title="Pause schedule" aria-label={`Pause ${schedule.name}`} disabled={busyId===schedule.id} onClick={()=>perform(schedule,"pause")} className="rounded-lg p-2 text-slate-400 hover:bg-amber-500/10 hover:text-amber-200 disabled:opacity-35"><Pause size={15}/></button>:schedule.status==="PAUSED"?<button title="Resume schedule" aria-label={`Resume ${schedule.name}`} disabled={busyId===schedule.id} onClick={()=>perform(schedule,"resume")} className="rounded-lg p-2 text-slate-400 hover:bg-green-500/10 hover:text-green-200 disabled:opacity-35"><Play size={15}/></button>:null}{schedule.status!=="DISABLED"&&schedule.status!=="COMPLETED"&&<button title="Disable schedule" aria-label={`Disable ${schedule.name}`} disabled={busyId===schedule.id} onClick={()=>perform(schedule,"disable")} className="rounded-lg p-2 text-slate-500 hover:bg-red-500/10 hover:text-red-300 disabled:opacity-35"><Trash2 size={15}/></button>}</div></td></tr>;})}</tbody></table></div>}
    </section>
    {notice&&<div role={notice.type==="error"?"alert":"status"} className={`fixed bottom-5 right-5 z-[100] max-w-sm rounded-xl border px-4 py-3 text-sm shadow-xl ${notice.type==="success"?"border-green-500/20 bg-[#14241f] text-green-200":"border-red-500/20 bg-[#2a171c] text-red-200"}`}>{notice.text}</div>}
    {(showCreate||editing)&&<ScheduleFormModal key={editing?.id||"create"} schedule={editing} onClose={()=>{setShowCreate(false);setEditing(null);}} onSave={save}/>}
    {historySchedule&&<HistoryDialog schedule={historySchedule} onClose={()=>setHistorySchedule(null)} onOpenJob={jobId=>{setHistorySchedule(null);onOpenJob?.(jobId);}}/>}
  </div>;
}
