"use client";
import { useEffect, useState } from "react";
import { errorText, getJson } from "@/lib/api";
import { useProvinceNames } from "@/lib/catalog";
import type { PostPage } from "@/lib/posts";
import { PostCard } from "./PostCard";
import { ProvincePicker, type PickedProvince } from "./ProvincePicker";

const STORAGE_KEY = "find.province";

function remembered(): PickedProvince | undefined {
  try {
    const value = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "null") as PickedProvince | null;
    return value && typeof value.code === "string" && typeof value.name === "string" ? value : undefined;
  } catch {
    // catch-ok: browser code; storage may be blocked or hold an old value, then no province is preselected
    return undefined;
  }
}

function remember(value?: PickedProvince) {
  try {
    if (value) localStorage.setItem(STORAGE_KEY, JSON.stringify(value));
    else localStorage.removeItem(STORAGE_KEY);
  } catch {
    // catch-ok: browser code; private mode may refuse storage, the choice then lasts for this page only
  }
}

/** Home: the remembered province and the latest posts there (all provinces when none is picked). */
export function HomeFeed() {
  const [province, setProvince] = useState<PickedProvince>();
  const [ready, setReady] = useState(false);
  const [page, setPage] = useState<PostPage>();
  const [error, setError] = useState("");
  const names = useProvinceNames(page?.items.flatMap((p) => (p.province_new ? [p.province_new] : [])) ?? []);

  useEffect(() => { setProvince(remembered()); setReady(true); }, []);
  useEffect(() => {
    if (!ready) return;
    const controller = new AbortController();
    setError("");
    const query = new URLSearchParams({ limit: "10", ...(province ? { province: province.code } : {}) });
    getJson<PostPage>("posts?" + query, controller.signal).then(setPage, (failure: unknown) => {
      // catch-ok: browser code; the error is shown to the user
      if (!controller.signal.aborted) setError(errorText(failure));
    });
    return () => controller.abort();
  }, [province, ready]);

  const choose = (next?: PickedProvince) => { remember(next); setProvince(next); };

  return <section className="panel" aria-labelledby="latest-heading">
    <ProvincePicker value={province} onChange={choose} />
    <h2 id="latest-heading">Tin mới{province ? ` ở ${province.name}` : ""}</h2>
    {error && <p className="form-error" role="alert">{error}</p>}
    {!page && !error && <p className="muted">Đang tải…</p>}
    {page && page.items.length === 0 && <p className="muted">Chưa có tin nào.</p>}
    {page && page.items.length > 0 && <ul className="post-list">
      {page.items.map((p) => <PostCard key={p.id} post={p} provinceName={p.province_new && names.get(p.province_new)} />)}
    </ul>}
  </section>;
}
