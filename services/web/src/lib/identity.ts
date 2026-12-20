import "server-only";
import "@/lib/site";
import { callJson, UpstreamProblem } from "@platform/web-core/http";
import { ledger as coreLedger, orNull, type LedgerEntry as CoreLedgerEntry } from "@platform/web-core/identity";
import type { Calendar, Gender } from "@/lib/types";

// The site-agnostic identity client (guests, me, entitlements, logins, passwords, identities) is the core's.
export * from "@platform/web-core/identity";

// Tử vi only: the birth profile and its public share link (contracts/openapi/identity-svc.yaml).
export type ProfileBirth = { birth: string; zone: string; gender: Gender };
export type ProfileRequest = { label: string; birth: ProfileBirth; calendar: Calendar };
export type Profile = { id: string; label: string; birth: ProfileBirth; calendar: Calendar; locked: boolean };
export type Topic = "TinhDuyen" | "SuNghiep" | "TaiLoc" | "SucKhoe" | "GiaDao" | "VanNam";
export type LedgerEntry = CoreLedgerEntry<Topic>;
export type ShareLink = { share_id: string; created_at: string };
/** Full decrypted birth: server-only; a public page may show only gender, giờ and năm can chi. */
export type SharedProfile = { birth: ProfileBirth; calendar: Calendar };

/** How a saved relative relates to the account owner; the first ten imply a gender (identity answers 400 on a mismatch). */
export type Relation = "con_trai" | "con_gai" | "vo" | "chong" | "bo" | "me" | "anh" | "chi" | "em_trai" | "em_gai" | "chau" | "khac";
export type RelativeRequest = { relation: Relation; label: string; birth: ProfileBirth; calendar: Calendar };
/** `locked` after the first question about the relative: birth and relation fixed, no delete. */
export type Relative = RelativeRequest & { id: string; locked: boolean };

const SHARE_ID = /^[A-Za-z0-9_-]{22}$/;
const RELATIVE_ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** A relative id that is not a UUID is nobody's: answered as identity would, without calling it. */
function relativePath(id: string): string {
  if (!RELATIVE_ID.test(id)) throw new UpstreamProblem(404, "not_found");
  return `/me/relatives/${id}`;
}

/** The account's credit and pass history; `topic` is a tử vi Q&A topic. */
export function ledger(bearer: string): Promise<LedgerEntry[]> {
  return coreLedger(bearer) as Promise<LedgerEntry[]>;
}

/** The caller's profile, or null when there is none yet. */
export function getProfile(bearer: string): Promise<Profile | null> {
  return orNull(callJson<Profile>("identity", "/me/profile", { bearer }));
}
/** Throws UpstreamProblem(409, "profile_locked") when a locked birth would change. */
export function putProfile(bearer: string, req: ProfileRequest): Promise<Profile> {
  return callJson<Profile>("identity", "/me/profile", { method: "PUT", bearer, body: req });
}
export function deleteProfile(bearer: string): Promise<void> {
  return callJson<void>("identity", "/me/profile", { method: "DELETE", bearer });
}

/** The account's saved relatives (at most 2), oldest first; tử vi accounts only (a guest gets 404). */
export function listRelatives(bearer: string): Promise<Relative[]> {
  return callJson<Relative[]>("identity", "/me/relatives", { bearer });
}
/** One relative of the caller's account, or null when it is not theirs (or the id is malformed). */
export async function getRelative(bearer: string, id: string): Promise<Relative | null> {
  if (!RELATIVE_ID.test(id)) return null;
  return orNull(callJson<Relative>("identity", relativePath(id), { bearer }));
}
/** Throws UpstreamProblem(409, "relatives_full") at 2 relatives; a relation/gender mismatch is a 400. */
export function createRelative(bearer: string, req: RelativeRequest): Promise<Relative> {
  return callJson<Relative>("identity", "/me/relatives", { method: "POST", bearer, body: req });
}
/** Throws UpstreamProblem(409, "profile_locked" | "relative_locked") when a locked birth or relation would change. */
export async function updateRelative(bearer: string, id: string, req: RelativeRequest): Promise<Relative> {
  return callJson<Relative>("identity", relativePath(id), { method: "PUT", bearer, body: req });
}
/** Throws UpstreamProblem(409, "relative_locked") once the relative was asked about. */
export async function deleteRelative(bearer: string, id: string): Promise<void> {
  return callJson<void>("identity", relativePath(id), { method: "DELETE", bearer });
}

/** The active share link, or null. */
export function getShare(bearer: string): Promise<ShareLink | null> {
  return orNull(callJson<ShareLink>("identity", "/me/profile/share", { bearer }));
}
/** Idempotent; UpstreamProblem(409, "no_profile") without a profile. */
export function createShare(bearer: string): Promise<ShareLink> {
  return callJson<ShareLink>("identity", "/me/profile/share", { method: "PUT", bearer });
}
export function deleteShare(bearer: string): Promise<void> {
  return callJson<void>("identity", "/me/profile/share", { method: "DELETE", bearer });
}
/** Resolves a public share id (internal token only); null for a malformed, unknown or revoked id. */
export async function resolveShare(shareId: string): Promise<SharedProfile | null> {
  if (!SHARE_ID.test(shareId)) return null;
  return orNull(callJson<SharedProfile>("identity", `/shares/${shareId}`));
}
