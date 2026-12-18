import test from "node:test";
import assert from "node:assert/strict";
import { copyAiContent, getAiComparison, hasGeneratedAiResult, parseAiContentBlocks } from "./aiContentWorkspace.js";

test("completed AI jobs with a result expose full comparison content", () => {
  const job = { type: "AI_CONTENT", status: "COMPLETED", payload: JSON.stringify({ inputText: "Original input" }), result: "Complete output\nSecond line" };
  assert.equal(hasGeneratedAiResult(job), true);
  assert.deepEqual(getAiComparison(job), { input: "Original input", output: "Complete output\nSecond line" });
});

test("empty, failed and non-AI results do not expose content actions", () => {
  assert.equal(hasGeneratedAiResult({ type: "AI_CONTENT", status: "FAILED", result: "output" }), false);
  assert.equal(hasGeneratedAiResult({ type: "AI_CONTENT", status: "COMPLETED", result: "  " }), false);
  assert.equal(hasGeneratedAiResult({ type: "SEND_EMAIL", status: "COMPLETED", result: "output" }), false);
});

test("content parser separates paragraphs, headings, both list types and fenced JSON", () => {
  const blocks = parseAiContentBlocks("# Summary\nA paragraph\n\n- One\n- Two\n\n1. First\n2. Second\n\n```json\n{\"ok\":true}\n```", false);
  assert.deepEqual(blocks.map(block => block.type), ["heading", "paragraph", "ul", "ol", "code"]);
  assert.deepEqual(blocks[2].items, ["One", "Two"]);
  assert.equal(parseAiContentBlocks("{\"ok\":true}", true)[0].text, "{\n  \"ok\": true\n}");
});

test("content is treated as text rather than HTML", () => {
  const blocks = parseAiContentBlocks("<img src=x onerror=alert(1)>");
  assert.equal(blocks[0].type, "paragraph");
  assert.equal(blocks[0].text, "<img src=x onerror=alert(1)>");
});

test("copy writes the complete content and reports clipboard errors", async () => {
  let copied = "";
  await copyAiContent({ writeText: async value => { copied = value; } }, "first line\nsecond line");
  assert.equal(copied, "first line\nsecond line");
  await assert.rejects(copyAiContent({ writeText: async () => { throw new Error("denied"); } }, "text"), /denied/);
  await assert.rejects(copyAiContent(null, "text"), /Clipboard access is unavailable/);
});
