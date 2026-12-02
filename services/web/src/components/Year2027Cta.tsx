"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { loadSubject } from "@/lib/subject";

/**
 * The 2027 pages are static, so the server cannot know the viewer; this browser's saved subject is a
 * good hint for the label. /vi/nam-2027 decides on the server: Hỏi thầy for a saved chart, else the form.
 */
export function Year2027Cta({ year, newLabel }: { year: number; newLabel: string }) {
  const [known, setKnown] = useState(false);
  useEffect(() => setKnown(loadSubject() !== null), []);
  return (
    <Link href="/vi/nam-2027" className="btn btn-ghost" prefetch={false}>
      {known ? `Xem năm ${year} của riêng con` : newLabel}
    </Link>
  );
}
