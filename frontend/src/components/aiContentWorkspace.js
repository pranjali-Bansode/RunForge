export function getAiPayload(job) {
  if (!job?.payload) return {};
  if (typeof job.payload === "string") {
    try { return JSON.parse(job.payload); } catch { return {}; }
  }
  return job.payload;
}

export function hasGeneratedAiResult(job) {
  return job?.type?.toUpperCase() === "AI_CONTENT"
    && job.status?.toUpperCase() === "COMPLETED"
    && typeof job.result === "string"
    && Boolean(job.result.trim());
}

export function getAiComparison(job) {
  const payload = getAiPayload(job);
  return {
    input: typeof payload.inputText === "string" ? payload.inputText : "",
    output: typeof job?.result === "string" ? job.result : "",
  };
}

export function parseAiContentBlocks(value, json = false) {
  const source = typeof value === "string" ? value : "";
  if (json) {
    try { return [{ type: "json", text: JSON.stringify(JSON.parse(source), null, 2) }]; }
    catch { return [{ type: "json", text: source }]; }
  }

  const blocks = [];
  let paragraph = [];
  let list = [];
  let listType = "ul";
  let code = [];
  let inCode = false;
  const flushParagraph = () => {
    if (paragraph.length) blocks.push({ type: "paragraph", text: paragraph.join("\n") });
    paragraph = [];
  };
  const flushList = () => {
    if (list.length) blocks.push({ type: listType, items: list });
    list = [];
  };
  source.split(/\r?\n/).forEach(line => {
    if (line.trim().startsWith("```")) {
      flushParagraph(); flushList();
      if (inCode) { blocks.push({ type: "code", text: code.join("\n") }); code = []; }
      inCode = !inCode;
      return;
    }
    if (inCode) { code.push(line); return; }
    const heading = line.match(/^\s{0,3}(#{1,6})\s+(.+)$/);
    if (heading) {
      flushParagraph(); flushList();
      blocks.push({ type: "heading", level: Math.min(heading[1].length, 4), text: heading[2].replace(/\s+#+\s*$/, "") });
      return;
    }
    const unordered = line.match(/^\s*[-*+]\s+(.+)$/);
    const ordered = line.match(/^\s*\d+[.)]\s+(.+)$/);
    if (unordered || ordered) {
      flushParagraph();
      const nextType = unordered ? "ul" : "ol";
      if (list.length && listType !== nextType) flushList();
      listType = nextType;
      list.push((unordered || ordered)[1]);
      return;
    }
    flushList();
    if (!line.trim()) flushParagraph();
    else paragraph.push(line);
  });
  flushList(); flushParagraph();
  if (inCode && code.length) blocks.push({ type: "code", text: code.join("\n") });
  return blocks;
}

export async function copyAiContent(clipboard, content) {
  if (!clipboard || typeof clipboard.writeText !== "function") {
    throw new Error("Clipboard access is unavailable in this browser.");
  }
  await clipboard.writeText(content);
}
