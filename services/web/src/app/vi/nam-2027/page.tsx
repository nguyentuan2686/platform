import { redirect } from "next/navigation";
import { degradeOrThrow } from "@/lib/degrade";
import { getProfile } from "@/lib/identity";
import { getViewer } from "@/lib/session";
import { YEAR_ASK } from "@/lib/year2027";

export const dynamic = "force-dynamic";

/**
 * "Xem năm 2027 của riêng con": with a saved chart, straight to Hỏi thầy with Vận năm and the 2027
 * question filled in (there is no yearly layer on the chart page yet); without one, to the birth form.
 */
export default async function Year2027() {
  let hasChart = false;
  try {
    const viewer = await getViewer();
    hasChart = viewer.kind !== "anon" && (await getProfile(viewer.token)) !== null;
  } catch (e) {
    degradeOrThrow(e, "year-2027-route"); // identity trouble: the form is always a safe place to land
  }
  redirect(hasChart ? YEAR_ASK : "/vi");
}
