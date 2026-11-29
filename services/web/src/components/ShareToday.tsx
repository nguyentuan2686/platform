"use client";

import { useState } from "react";

/**
 * Shares today's outlook: the areas and their levels plus a link to the site, never the birth data.
 * Uses the phone's share sheet when there is one, else copies the text.
 */
export function ShareToday({ text, url }: { text: string; url: string }) {
  const [status, setStatus] = useState("");
  async function share() {
    try {
      if (typeof navigator.share === "function") {
        await navigator.share({ title: "Vận hôm nay", text, url });
        return;
      }
      await navigator.clipboard.writeText(`${text}\n${url}`);
      setStatus("Đã chép, con dán vào tin nhắn để gửi nhé.");
    } catch {
      setStatus(""); // catch-ok: share sheet dismissed or no clipboard permission; nothing to report
    }
  }
  return (
    <div className="share-today">
      <button type="button" className="btn btn-ghost" onClick={() => void share()}>
        Chia sẻ vận hôm nay
      </button>
      <p className="share-status" aria-live="polite">
        {status}
      </p>
    </div>
  );
}
