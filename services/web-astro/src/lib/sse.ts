export type EventFrame = { name: string; data: unknown };

export function frames(text: string): EventFrame[] {
  return text.split(/\r?\n\r?\n/).flatMap((frame) => {
    const lines = frame.split(/\r?\n/);
    const name = lines.find((line) => line.startsWith("event:"))?.slice(6).trim();
    const content = lines.filter((line) => line.startsWith("data:")).map((line) => line.slice(5).replace(/^ /, "")).join("\n");
    if (!name || !content) return [];
    try { return [{ name, data: JSON.parse(content) }]; }
    catch { return []; } // catch-ok: Ignore incomplete or malformed server-sent events.
  });
}

export async function streamEvents(body: ReadableStream<Uint8Array>, notify: (frame: EventFrame) => void) {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let pending = "";
  try {
    for (;;) {
      const { value, done } = await reader.read();
      pending += decoder.decode(value, { stream: !done });
      const parts = pending.split(/\r?\n\r?\n/);
      pending = parts.pop() ?? "";
      for (const part of parts) frames(part).forEach(notify);
      if (pending.length > 65_536) throw new Error("Oversized event");
      if (done) {
        frames(pending).forEach(notify);
        return;
      }
    }
  } finally { reader.releaseLock(); }
}
