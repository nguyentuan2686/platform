import "server-only";
import "@/lib/site";
import { callJson } from "@platform/web-core/http";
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

const SHARE_ID = /^[A-Za-z0-9_-]{22}$/;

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
