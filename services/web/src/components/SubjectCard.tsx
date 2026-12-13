"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { draftMatches, loadSubject, subjectSummary, type BirthLike } from "@/lib/subject";

/**
 * "Người xem": who this chart is for. Everything but the name comes from the saved profile; the
 * name is read from this browser only (lib/subject) and shown when the stored draft is this person.
 */
export function SubjectCard({ birth, hour, editable, compact = false }: { birth: BirthLike; hour: string; editable: boolean; compact?: boolean }) {
  const [name, setName] = useState("");
  useEffect(() => {
    const d = loadSubject();
    if (d && draftMatches(d, birth)) setName(d.name);
  }, [birth]);
  const s = subjectSummary({ name, birth, hour });
  return (
    <section className={`subject${compact ? " subject-compact" : ""}`} aria-label="Người xem">
      <p className="subject-label">Người xem</p>
      <p className="subject-name">
        {s.name} <span className="subject-gender">· {s.gender}</span>
      </p>
      <dl className="subject-kv">
        <div>
          <dt>Dương lịch</dt>
          <dd className="subject-num">{s.solar}</dd>
        </div>
        <div>
          <dt>Âm lịch</dt>
          <dd className="subject-num">{s.lunar.replace(" âm lịch", "")}</dd>
        </div>
        <div>
          <dt>Giờ sinh</dt>
          <dd className="subject-num">{s.time}</dd>
        </div>
        <div>
          <dt>Năm</dt>
          <dd>{s.year.replace(/^năm /, "")}</dd>
        </div>
        {s.place && (
          <div>
            <dt>Nơi sinh</dt>
            <dd>{s.place}</dd>
          </div>
        )}
      </dl>
      {editable && (
        <Link href="/vi" className="subject-edit">
          Sửa thông tin
        </Link>
      )}
    </section>
  );
}
