"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { startTransition } from "react";
import { Sage } from "@/components/Sage";

/**
 * A page that failed to render (usually an upstream that was slow or down). "Thử lại" asks the
 * server again: reset() alone would only re-render the failed client tree.
 */
export default function ViError({ reset }: { error: Error; reset: () => void }) {
  const router = useRouter();
  return (
    <main className="ask-page error-page">
      <Sage mood="greet" className="ask-sage" />
      <h1 className="h-display">Lão Thiên Cơ cần một lát</h1>
      <p className="lead">Ta đang cần chút thời gian để xem lại thiên cơ. Con chờ một lát rồi thử lại nhé.</p>
      <p className="error-actions">
        <button
          type="button"
          className="btn"
          onClick={() =>
            startTransition(() => {
              router.refresh();
              reset();
            })
          }
        >
          Thử lại
        </button>
        <Link href="/vi" className="btn btn-ghost">
          Về trang chủ
        </Link>
      </p>
    </main>
  );
}
