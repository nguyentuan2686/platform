"use client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { errorText, sendJson } from "@/lib/api";
import type { Domain, PostStatus } from "@/lib/posts";

type Props = { id: string; slug: string; domain: Domain; status: PostStatus; mine: boolean; title: string };

/** Detail actions: contact (later), share, and the owner's edit / renew / resolve / delete. */
export function PostActions({ id, slug, domain, status, mine, title }: Props) {
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  async function run(action: () => Promise<unknown>, done: string, then?: () => void) {
    setBusy(true); setError(""); setMessage("");
    try {
      await action();
      setMessage(done);
      if (then) then(); else router.refresh();
    } catch (failure) {
      // catch-ok: browser code; the error is shown to the user
      setError(errorText(failure));
    } finally {
      setBusy(false);
    }
  }

  async function share() {
    const url = window.location.href;
    setError(""); setMessage("");
    try {
      if (navigator.share) { await navigator.share({ title, url }); return; }
      await navigator.clipboard.writeText(url);
      setMessage("Đã sao chép liên kết.");
    } catch (failure) {
      // catch-ok: browser code; a closed share sheet is not an error, anything else shows the link to copy by hand
      if (failure instanceof DOMException && failure.name === "AbortError") return;
      setMessage("Sao chép liên kết này: " + url);
    }
  }

  const remove = () => {
    if (!window.confirm("Xóa tin này? Bạn không thể khôi phục lại.")) return;
    void run(() => sendJson(`posts/${id}`, "DELETE"), "Đã xóa tin.", () => router.push("/cua-toi"));
  };

  return <div className="post-actions">
    <div className="action-row">
      <button type="button" className="button" disabled>Liên hệ (sắp có)</button>
      <button type="button" className="button secondary" onClick={share}>Chia sẻ</button>
    </div>
    {mine && <div className="action-row" role="group" aria-label="Quản lý tin của bạn">
      <Link className="button secondary" href={`/dang-tin/${slug}?sua=${id}`}>Sửa</Link>
      {domain !== "PURPOSE" && status !== "HIDDEN" &&
        <button type="button" className="button secondary" disabled={busy} onClick={() => run(() => sendJson(`posts/${id}/renew`, "POST"), "Đã gia hạn tin thêm 30 ngày.")}>Gia hạn</button>}
      {status !== "RESOLVED" && status !== "HIDDEN" &&
        <button type="button" className="button secondary" disabled={busy} onClick={() => run(() => sendJson(`posts/${id}/status`, "POST", { status: "RESOLVED" }), "Đã đánh dấu là đã tìm thấy.")}>Đã tìm thấy</button>}
      <button type="button" className="button danger" disabled={busy} onClick={remove}>Xóa</button>
    </div>}
    {message && <p className="notice" role="status">{message}</p>}
    {error && <p className="form-error" role="alert">{error}</p>}
  </div>;
}
