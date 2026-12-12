"use client";
import Link from "next/link";
import { useEffect, useState } from "react";
import { getJson } from "@/lib/api";

type Viewer = { kind: "anon" | "guest" | "account"; display_name?: string; username?: string; email_masked?: string };

/** Header account entry: "Đăng nhập" for visitors, the account name (to the profile page) once signed in. */
export function AccountLink() {
  const [viewer, setViewer] = useState<Viewer>();
  useEffect(() => {
    const controller = new AbortController();
    getJson<Viewer>("viewer", controller.signal).then(setViewer, () => {
      /* catch-ok: browser code; the header falls back to the sign-in link */
      if (!controller.signal.aborted) setViewer({ kind: "anon" });
    });
    return () => controller.abort();
  }, []);
  if (viewer?.kind === "account") {
    return <Link className="account" href="/ho-so">{viewer.display_name || viewer.username || viewer.email_masked || "Tài khoản"}</Link>;
  }
  return <Link className="account" href="/dang-nhap">Đăng nhập</Link>;
}
