import "server-only";
import { provinceCodes, provinceQuery, pickProvince, type Dictionary, type PostPage, type PostSummary, type PostView, type ProvinceHit } from "./posts";
import { session, upstream } from "./upstreams";

/** A server-page read of find-svc: the data, or why there is none ("missing" = 404, "down" = unreachable or 5xx). */
export type Read<T> = { data: T } | { error: "missing" | "down" | "session" };

async function read<T>(path: string, signedIn = false): Promise<Read<T>> {
  const token = await session();
  if (signedIn && !token) return { error: "session" };
  try {
    const response = await upstream("find", path, { token });
    if (response.ok) return { data: await response.json() as T };
    if (response.status === 401 || response.status === 403) return { error: signedIn ? "session" : "missing" };
    if (response.status === 404 || response.status === 400) return { error: "missing" };
    console.warn("find-svc read failed", response.status);
    return { error: "down" };
  } catch (error) {
    // catch-ok: logged here; the page shows "temporarily unavailable" instead of an error page
    console.warn("find-svc unreachable", error instanceof Error ? error.name : "unknown");
    return { error: "down" };
  }
}

export const readPost = (id: string) => read<PostView>("/find/posts/" + encodeURIComponent(id));
export const readMine = () => read<{ items: PostSummary[] }>("/find/me/posts", true);

export function readPosts(query: { domain?: string; side?: string; province?: string; cursor?: string; limit?: number }) {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query)) if (value !== undefined && value !== "") params.set(key, String(value));
  return read<PostPage>("/find/posts?" + params);
}

let dictionary: { value: Dictionary; at: number } | undefined;

/** The dictionary for attribute labels, cached for 10 minutes; undefined when find-svc cannot give it (codes show instead). */
export async function readDictionary(): Promise<Dictionary | undefined> {
  if (dictionary && Date.now() - dictionary.at < 600_000) return dictionary.value;
  const result = await read<Dictionary>("/find/catalog/dictionary");
  if ("data" in result) dictionary = { value: result.data, at: Date.now() };
  return "data" in result ? result.data : dictionary?.value;
}

const provinceNames = new Map<string, string>();

/** Names for province codes through the catalog search (cached for the process; an unknown code keeps its code). */
export async function readProvinceNames(codes: string[]): Promise<Map<string, string>> {
  const missing = [...new Set(codes)].filter((c) => !provinceNames.has(c));
  await Promise.all(missing.map(async (code) => {
    const result = await read<ProvinceHit[]>("/find/catalog/provinces?" + new URLSearchParams({ q: provinceQuery(code), limit: "20" }));
    const name = "data" in result ? pickProvince(code, result.data) : undefined;
    if (name) provinceNames.set(code, name);
  }));
  return new Map(codes.flatMap((c) => (provinceNames.has(c) ? [[c, provinceNames.get(c)!] as [string, string]] : [])));
}

/** The province names a post needs (location and hometown). */
export const postProvinceNames = (post: PostView) => readProvinceNames(provinceCodes(post.location, post.attributes));
