export type SseEvent = { event: string; data: unknown };

/** Thrown by readSseStream when the stream holds more than `maxPending` characters without an event end. */
export class OversizedSseEvent extends Error {
  constructor() {
    super("oversized server-sent event");
    this.name = "OversizedSseEvent";
  }
}

/**
 * Reads a whole SSE response body (client-safe), passing each complete event to `onEvent` as it arrives. Bytes are
 * decoded as a stream, so a multibyte character split between chunks stays intact. A partial event at the end is
 * dropped (see createSseParser). Rejects when the connection breaks, or with OversizedSseEvent when more than
 * `maxPending` characters (default 64 KiB) arrive without completing a line, so a broken upstream cannot fill memory.
 */
export async function readSseStream(
  body: ReadableStream<Uint8Array>,
  onEvent: (e: SseEvent) => void,
  maxPending = 65_536,
): Promise<void> {
  const parser = createSseParser(onEvent);
  const reader = body.getReader();
  const decoder = new TextDecoder("utf-8");
  let sinceNewline = 0;
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      const text = decoder.decode(value, { stream: true });
      const nl = Math.max(text.lastIndexOf("\n"), text.lastIndexOf("\r"));
      sinceNewline = nl < 0 ? sinceNewline + text.length : text.length - nl - 1;
      if (sinceNewline > maxPending) throw new OversizedSseEvent();
      parser.push(text);
    }
    parser.push(decoder.decode());
  } finally {
    parser.end();
    reader.releaseLock();
  }
}

/**
 * Incremental Server-Sent Events parser (client-safe). Feed decoded text with `push`; each
 * complete event (ended by a blank line) is passed to `onEvent` with its `data` parsed as JSON
 * (kept as a string when it is not JSON). Handles events split across chunks, LF / CRLF / CR line
 * ends (also a CRLF split between chunks), comment lines and multi-line `data:`; unknown fields
 * are ignored. `end()` drops a partial event: the stream was cut, and half an event is not one.
 */
export function createSseParser(onEvent: (e: SseEvent) => void): { push(chunk: string): void; end(): void } {
  let buf = "";
  let event = "";
  let data: string[] = [];

  const dispatch = () => {
    const name = event || "message";
    const lines = data;
    event = "";
    data = [];
    if (lines.length === 0) return;
    const raw = lines.join("\n");
    let parsed: unknown = raw;
    try {
      parsed = JSON.parse(raw);
    } catch {
      /* catch-ok: not JSON, so the data stays text */
    }
    onEvent({ event: name, data: parsed });
  };

  const line = (l: string) => {
    if (l === "") return dispatch();
    if (l.startsWith(":")) return;
    const i = l.indexOf(":");
    const field = i < 0 ? l : l.slice(0, i);
    let value = i < 0 ? "" : l.slice(i + 1);
    if (value.startsWith(" ")) value = value.slice(1);
    if (field === "event") event = value;
    else if (field === "data") data.push(value);
  };

  return {
    push(chunk: string) {
      buf += chunk;
      let start = 0;
      for (let i = 0; i < buf.length; i++) {
        const c = buf[i];
        if (c !== "\n" && c !== "\r") continue;
        if (c === "\r") {
          if (i === buf.length - 1) break; // maybe the first half of CRLF: wait for the next chunk
          line(buf.slice(start, i));
          start = buf[i + 1] === "\n" ? i + 2 : i + 1;
          i = start - 1;
        } else {
          line(buf.slice(start, i));
          start = i + 1;
        }
      }
      buf = buf.slice(start);
    },
    end() {
      buf = "";
      event = "";
      data = [];
    },
  };
}
