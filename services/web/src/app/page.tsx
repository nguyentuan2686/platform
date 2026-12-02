import { permanentRedirect } from "next/navigation";

/** "/" is never a page of its own: 308 to /vi, so search engines take /vi as the canonical home. */
export default function Root(): never {
  permanentRedirect("/vi");
}
