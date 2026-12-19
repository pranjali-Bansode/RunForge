import assert from "node:assert/strict";
import test from "node:test";
import { getColorScheme, resolveThemeMode } from "./themePreferences.js";

test("dark, midnight, and light remain explicit theme modes", () => {
  assert.equal(resolveThemeMode("dark", false), "dark");
  assert.equal(resolveThemeMode("midnight", false), "midnight");
  assert.equal(resolveThemeMode("light", true), "light");
});

test("system mode follows both operating system preferences", () => {
  assert.equal(resolveThemeMode("system", true), "dark");
  assert.equal(resolveThemeMode("system", false), "light");
});

test("unknown saved modes fall back to dark and browser color scheme stays valid", () => {
  assert.equal(resolveThemeMode("unknown", false), "dark");
  assert.equal(getColorScheme("light"), "light");
  assert.equal(getColorScheme("midnight"), "dark");
});
