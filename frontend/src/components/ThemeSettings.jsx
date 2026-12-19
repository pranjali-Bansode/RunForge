import { Check, Monitor, Moon, MoonStar, Sun } from "lucide-react";
import { useTheme } from "../context/ThemeContext";

const MODES = [
  { id: "dark", label: "Dark", description: "RunForge's original dark appearance", Icon: Moon },
  { id: "midnight", label: "Midnight", description: "Near-black surfaces with subtle indigo accents", Icon: MoonStar },
  { id: "light", label: "Light", description: "A bright, high-contrast workspace", Icon: Sun },
  { id: "system", label: "System Default", description: "Follow your operating system preference", Icon: Monitor },
];

const ACCENTS = [
  { id: "indigo", label: "Indigo", color: "#6366f1" },
  { id: "violet", label: "Violet", color: "#8b5cf6" },
  { id: "blue", label: "Blue", color: "#3b82f6" },
  { id: "emerald", label: "Emerald", color: "#10b981" },
];

export default function ThemeSettings() {
  const { mode, accent, resolvedMode, setMode, setAccent } = useTheme();

  return (
    <section className="theme-settings mx-auto w-full max-w-5xl space-y-6">
      <header>
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-violet-400">Preferences</p>
        <h1 className="mt-2 text-3xl font-bold tracking-tight">Theme customization</h1>
        <p className="mt-2 max-w-2xl text-sm text-slate-400">Choose how RunForge looks. Your preference is saved in this browser and applied throughout the workspace.</p>
      </header>

      <section className="theme-settings-card rounded-2xl border p-5 sm:p-6">
        <div>
          <h2 className="text-base font-semibold">Appearance</h2>
          <p className="mt-1 text-sm text-slate-400">Select a theme for the entire application.</p>
        </div>
        <div className="mt-5 grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          {MODES.map(({ id, label, description, Icon }) => {
            const selected = mode === id;
            return (
              <button
                key={id}
                type="button"
                aria-pressed={selected}
                onClick={() => setMode(id)}
                className={`theme-choice rounded-xl border p-4 text-left transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-violet-500 ${selected ? "is-selected" : ""}`}
              >
                <div className="flex items-center justify-between">
                  <span className="theme-choice-icon flex h-10 w-10 items-center justify-center rounded-xl"><Icon size={19} /></span>
                  {selected && <Check size={17} className="theme-accent-text" aria-hidden="true" />}
                </div>
                <span className="mt-4 block text-sm font-semibold">{label}</span>
                <span className="mt-1 block text-xs leading-5 text-slate-400">{description}</span>
              </button>
            );
          })}
        </div>
        {mode === "system" && <p className="mt-3 text-xs text-slate-500">Currently using {resolvedMode} appearance based on your system setting.</p>}
      </section>

      <section className="theme-settings-card rounded-2xl border p-5 sm:p-6">
        <div>
          <h2 className="text-base font-semibold">Accent color</h2>
          <p className="mt-1 text-sm text-slate-400">Used for navigation, primary actions, focus states, and charts.</p>
        </div>
        <div className="mt-5 flex flex-wrap gap-3">
          {ACCENTS.map(option => {
            const selected = accent === option.id;
            return (
              <button
                key={option.id}
                type="button"
                aria-pressed={selected}
                aria-label={`${option.label} accent${selected ? ", selected" : ""}`}
                onClick={() => setAccent(option.id)}
                className={`theme-accent-choice inline-flex items-center gap-2.5 rounded-xl border px-4 py-3 text-sm font-medium transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-violet-500 ${selected ? "is-selected" : ""}`}
              >
                <span className="h-4 w-4 rounded-full" style={{ backgroundColor: option.color }} />
                {option.label}
                {selected && <Check size={15} className="theme-accent-text" />}
              </button>
            );
          })}
        </div>
      </section>
    </section>
  );
}
