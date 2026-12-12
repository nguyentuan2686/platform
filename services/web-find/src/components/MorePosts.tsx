"use client";
import { useState } from "react";
import { errorText, getJson } from "@/lib/api";
import { useProvinceNames } from "@/lib/catalog";
import type { PostPage, PostSummary } from "@/lib/posts";
import { PostCard } from "./PostCard";

/** The "Xem thêm" pager of a list: fetches the next page through the BFF with the list's filters and cursor. */
export function MorePosts({ query, cursor: first }: { query: Record<string, string>; cursor?: string }) {
  const [items, setItems] = useState<PostSummary[]>([]);
  const [cursor, setCursor] = useState(first);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const names = useProvinceNames(items.flatMap((p) => (p.province_new ? [p.province_new] : [])));

  async function more() {
    if (!cursor) return;
    setBusy(true); setError("");
    try {
      const page = await getJson<PostPage>("posts?" + new URLSearchParams({ ...query, cursor }));
      setItems((previous) => [...previous, ...page.items]);
      setCursor(page.next_cursor);
    } catch (failure) {
      // catch-ok: browser code; the error is shown to the user
      setError(errorText(failure));
    } finally {
      setBusy(false);
    }
  }

  return <>
    {items.length > 0 && <ul className="post-list">{items.map((p) => <PostCard key={p.id} post={p} provinceName={p.province_new && names.get(p.province_new)} />)}</ul>}
    {error && <p className="form-error" role="alert">{error}</p>}
    {cursor && <button type="button" className="button secondary more" onClick={more} disabled={busy}>{busy ? "Đang tải…" : "Xem thêm"}</button>}
  </>;
}
