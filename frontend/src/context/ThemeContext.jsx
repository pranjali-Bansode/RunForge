import { createContext, useCallback, useContext, useEffect, useLayoutEffect, useMemo, useState } from "react";
import { ACCENT_COLORS, resolveThemeMode, THEME_MODES, getColorScheme } from "./themePreferences";

const STORAGE_KEY = "runforge-theme-preferences";
const DEFAULT_PREFERENCES = { mode: "dark", accent: "indigo" };
const ThemeContext = createContext(null);

function readPreferences() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY));
    return {
      mode: THEME_MODES.includes(saved?.mode) ? saved.mode : DEFAULT_PREFERENCES.mode,
      accent: ACCENT_COLORS.includes(saved?.accent) ? saved.accent : DEFAULT_PREFERENCES.accent,
    };
  } catch {
    return DEFAULT_PREFERENCES;
  }
}

export function ThemeProvider({ children }) {
  const [preferences, setPreferences] = useState(readPreferences);
  const [systemPrefersDark, setSystemPrefersDark] = useState(() =>
    window.matchMedia?.("(prefers-color-scheme: dark)")?.matches ?? true,
  );

  useEffect(() => {
    const media = window.matchMedia?.("(prefers-color-scheme: dark)");
    if (!media) return undefined;
    const update = event => setSystemPrefersDark(event.matches);
    media.addEventListener("change", update);
    return () => media.removeEventListener("change", update);
  }, []);

  const resolvedMode = resolveThemeMode(preferences.mode, systemPrefersDark);

  useLayoutEffect(() => {
    document.documentElement.dataset.theme = resolvedMode;
    document.documentElement.dataset.themeMode = preferences.mode;
    document.documentElement.dataset.accent = preferences.accent;
    document.documentElement.style.colorScheme = getColorScheme(resolvedMode);
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(preferences));
    } catch {
      // The selected theme remains active for this session if storage is unavailable.
    }
  }, [preferences, resolvedMode]);

  const setMode = useCallback(mode => setPreferences(current => ({ ...current, mode })), []);
  const setAccent = useCallback(accent => setPreferences(current => ({ ...current, accent })), []);
  const value = useMemo(() => ({ ...preferences, resolvedMode, setMode, setAccent }), [preferences, resolvedMode, setMode, setAccent]);

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>;
}

// eslint-disable-next-line react-refresh/only-export-components
export function useTheme() {
  const value = useContext(ThemeContext);
  if (!value) throw new Error("useTheme must be used within ThemeProvider");
  return value;
}
