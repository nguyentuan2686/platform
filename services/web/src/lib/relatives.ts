/**
 * The relatives an account may save (at most 2): how they relate to the owner, the Vietnamese labels the
 * web shows (identity keeps only the wire value) and the gender a relation implies (identity answers
 * 400 relation_gender_mismatch otherwise). Shared by the account page and later the chart and Q&A pickers.
 */
import type { Relation } from "@/lib/identity";
import type { Gender } from "@/lib/types";

export const MAX_RELATIVES = 2;
/** identity-svc: a label is 1 to 40 characters. */
export const LABEL_MAX = 40;

export const RELATIONS: readonly Relation[] = [
  "con_trai",
  "con_gai",
  "vo",
  "chong",
  "bo",
  "me",
  "anh",
  "chi",
  "em_trai",
  "em_gai",
  "chau",
  "khac",
];

export const RELATION_LABEL: Record<Relation, string> = {
  con_trai: "Con trai",
  con_gai: "Con gái",
  vo: "Vợ",
  chong: "Chồng",
  bo: "Bố",
  me: "Mẹ",
  anh: "Anh trai",
  chi: "Chị gái",
  em_trai: "Em trai",
  em_gai: "Em gái",
  chau: "Cháu",
  khac: "Khác",
};

const MALE: readonly Relation[] = ["con_trai", "chong", "bo", "anh", "em_trai"];
const FEMALE: readonly Relation[] = ["con_gai", "vo", "me", "chi", "em_gai"];

/** The gender a relation fixes, or null when the visitor picks it (Cháu, Khác). */
export function impliedGender(r: Relation): Gender | null {
  if (MALE.includes(r)) return "male";
  if (FEMALE.includes(r)) return "female";
  return null;
}

export const isRelation = (v: unknown): v is Relation => typeof v === "string" && (RELATIONS as readonly string[]).includes(v);

/** The saved solar birth as the form and the card show it: dd/mm/yyyy and HH:mm. */
export function relativeSummary(b: { birth: string; zone: string; gender: Gender }): { date: string; time: string } {
  const [day, time = ""] = b.birth.split("T");
  const [y, m, d] = day.split("-");
  return { date: `${d}/${m}/${y}`, time: time.slice(0, 5) };
}

/** "Má Hai (Mẹ)": how a relative is named in pickers, headings and the Q&A. */
export const relativeName = (r: { label: string; relation: Relation }): string => `${r.label} (${RELATION_LABEL[r.relation]})`;

/** The line over an answer (live, history, reading page) read on a relative's chart. */
export const readOnLine = (r: { label: string; relation: Relation }): string => `Luận theo lá số của ${relativeName(r)}`;
