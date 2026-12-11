"use client";
import { useEffect, useState } from "react";
import { getJson } from "./api";
import { pickProvince, provinceQuery } from "./posts";

/** GET /find/catalog/provinces hit (new province or a pre-merger one with its new code). */
export type ProvinceHit = { code: string; name: string; new_code?: string; new_name?: string; old: boolean };
/** The merged dictionary document (item categories, species and breeds, colors, materials, place types, topics). */
export type Dictionary = Record<string, unknown>;

let dictionaryCache: Promise<Dictionary> | undefined;

/** The dictionary, fetched once per page load and shared by every caller. */
export function loadDictionary(): Promise<Dictionary> {
  dictionaryCache ??= getJson<Dictionary>("catalog/dictionary").catch((error: unknown) => {
    dictionaryCache = undefined;
    throw error;
  });
  return dictionaryCache;
}

export function useDictionary(): { dictionary?: Dictionary; error?: unknown } {
  const [state, setState] = useState<{ dictionary?: Dictionary; error?: unknown }>({});
  useEffect(() => {
    let live = true;
    loadDictionary().then((dictionary) => { if (live) setState({ dictionary }); },
      (error: unknown) => { if (live) setState({ error }); });
    return () => { live = false; };
  }, []);
  return state;
}

/** Province suggestions for a typed query (debounced 200 ms; empty query = no request). */
export function useProvinces(query: string, limit = 10): { hits: ProvinceHit[]; loading: boolean; error?: unknown } {
  const [state, setState] = useState<{ hits: ProvinceHit[]; loading: boolean; error?: unknown }>({ hits: [], loading: false });
  useEffect(() => {
    const q = query.trim();
    if (!q) { setState({ hits: [], loading: false }); return; }
    const controller = new AbortController();
    setState((previous) => ({ ...previous, loading: true }));
    const timer = setTimeout(() => {
      getJson<ProvinceHit[]>("catalog/provinces?" + new URLSearchParams({ q, limit: String(limit) }), controller.signal)
        .then((hits) => setState({ hits, loading: false }),
          (error: unknown) => { if (!controller.signal.aborted) setState({ hits: [], loading: false, error }); });
    }, 200);
    return () => { clearTimeout(timer); controller.abort(); };
  }, [query, limit]);
  return state;
}

const provinceNameCache = new Map<string, Promise<string | undefined>>();

function provinceName(code: string): Promise<string | undefined> {
  let pending = provinceNameCache.get(code);
  if (!pending) {
    pending = getJson<ProvinceHit[]>("catalog/provinces?" + new URLSearchParams({ q: provinceQuery(code), limit: "20" }))
      .then((hits) => pickProvince(code, hits), () => {
        // catch-ok: browser code; a failed lookup shows the code and is retried on the next page load
        provinceNameCache.delete(code);
        return undefined;
      });
    provinceNameCache.set(code, pending);
  }
  return pending;
}

/** Display names for province codes (looked up once per page load); a code without a name yet is absent. */
export function useProvinceNames(codes: string[]): Map<string, string> {
  const [names, setNames] = useState<Map<string, string>>(new Map());
  const key = [...new Set(codes)].sort().join(",");
  useEffect(() => {
    let live = true;
    const list = key ? key.split(",") : [];
    Promise.all(list.map(async (code) => [code, await provinceName(code)] as const)).then((pairs) => {
      if (live) setNames(new Map(pairs.filter((p): p is readonly [string, string] => !!p[1])));
    });
    return () => { live = false; };
  }, [key]);
  return names;
}
