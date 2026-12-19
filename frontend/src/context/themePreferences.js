export const THEME_MODES = ["dark", "midnight", "light", "system"];
export const ACCENT_COLORS = ["indigo", "violet", "blue", "emerald"];

export function resolveThemeMode(mode, systemPrefersDark) {
  if (mode === "system") return systemPrefersDark ? "dark" : "light";
  return THEME_MODES.includes(mode) && mode !== "system" ? mode : "dark";
}

export function getColorScheme(mode) {
  return mode === "light" ? "light" : "dark";
}
