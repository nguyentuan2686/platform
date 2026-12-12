"use client";
import { useEffect, useState, type FormEvent } from "react";
import Link from "next/link";
import { api, message } from "@/lib/client";
import { Turnstile } from "@platform/web-core/ui/Turnstile";

type Viewer = { kind: "anon" | "guest" | "account"; display_name?: string; username?: string; email_masked?: string };
type Product = { product_code?: string; code?: string; label?: string; name?: string; amount: number };
type Order = { order_id: string; code: string; status: string; payment?: {
  kind: "VIETQR"; bank_code: string; account_number: string; account_name: string; content: string; qr_image_url: string; amount: number;
} };
const money = (value: number) => new Intl.NumberFormat("vi", { style: "currency", currency: "VND" }).format(value);

export function AccountWorkspace({ turnstileSiteKey, providers, oauthError }: {
  turnstileSiteKey: string;
  providers: { id: string; name: string }[];
  oauthError: boolean;
}) {
  const [viewer, setViewer] = useState<Viewer>(), [mode, setMode] = useState("magic"),
    [error, setError] = useState(oauthError ? "Không hoàn tất được đăng nhập. Bạn có thể thử lại." : "");
  const [notice, setNotice] = useState(""), [busy, setBusy] = useState(false), [recovery, setRecovery] = useState("");
  const [products, setProducts] = useState<Product[]>([]), [order, setOrder] = useState<Order>(), [orderStatus, setOrderStatus] = useState("");
  const [credits, setCredits] = useState<number>();
  const [challengeAttempt, setChallengeAttempt] = useState(0);

  async function refresh(signal?: AbortSignal) {
    const current = await api<Viewer>("viewer", "GET", undefined, signal);
    if (signal?.aborted) return;
    setViewer(current);
    if (current.kind === "account") {
      const [productsResult, balance] = await Promise.allSettled([
        api<Product[]>("products", "GET", undefined, signal), api<{ credits: number }>("entitlements", "GET", undefined, signal),
      ]);
      if (signal?.aborted) return;
      if (productsResult.status === "fulfilled") setProducts(productsResult.value);
      if (balance.status === "fulfilled") setCredits(balance.value.credits);
    }
  }
  useEffect(() => {
    const controller = new AbortController();
    void refresh(controller.signal).catch((error) => { if (!controller.signal.aborted) setError(message(error)); });
    return () => controller.abort();
  }, []);
  async function doAction(action: () => Promise<void>) {
    setBusy(true); setError(""); setNotice("");
    try { await action(); } catch (error) { setError(message(error)); /* catch-ok: browser code; the error is shown to the user */ } finally { setBusy(false); }
  }
  function login(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const proof = form.get("cf-turnstile-response");
    form.delete("cf-turnstile-response");
    if (mode !== "magic" && turnstileSiteKey && !proof) {
      setError("Hoàn thành xác minh trước khi tiếp tục.");
      return;
    }
    if (typeof proof === "string" && proof) form.set("turnstile_token", proof);
    const fields = Object.fromEntries(form.entries());
    const body = Object.fromEntries(Object.entries(fields).filter(([, value]) => value !== ""));
    void doAction(async () => {
      const result = await api<{ signedIn?: boolean; recoveryCode?: string }>("auth/" + mode, "POST", body)
        .finally(() => setChallengeAttempt((attempt) => attempt + 1));
      if (result?.signedIn) { if (result.recoveryCode) setRecovery(result.recoveryCode); await refresh(); }
      else setNotice("Nếu thông tin hợp lệ, hãy kiểm tra hộp thư để tiếp tục.");
    });
  }
  function checkout(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    void doAction(async () => {
      const created = await api<Order>("orders", "POST", { product_code: form.get("product"), adult_confirmed: form.get("adult") === "on" });
      setOrder(created); setOrderStatus(created.status);
    });
  }
  return <div className="workspace-grid">
    <section className="panel"><h2>{viewer?.kind === "account" ? "Phiên đăng nhập" : "Đăng nhập"}</h2>
      {!viewer && !error ? <p role="status">Đang tải tài khoản…</p> : viewer?.kind === "account" ? <>
        <p>{viewer.display_name || viewer.username || viewer.email_masked}</p>
        {credits !== undefined && <p><strong>{credits}</strong> lượt hỏi trong tài khoản.</p>}
        <div className="action-row"><button className="button secondary" disabled={busy} onClick={() => void doAction(async () => {
          await api("auth/logout", "DELETE"); setRecovery(""); setOrder(undefined); await refresh();
        })}>Đăng xuất</button></div>
      </> : <form className="form-stack" onSubmit={login}>
        <label>Cách đăng nhập<select value={mode} onChange={(event) => setMode(event.target.value)}>
          <option value="magic">Gửi liên kết qua email</option><option value="login">Tên đăng nhập và mật khẩu</option>
          <option value="signup">Tạo tài khoản</option><option value="reset-request">Quên mật khẩu</option>
          <option value="recover">Dùng mã khôi phục</option>
        </select></label>
        {(mode === "magic" || mode === "signup") && <label>Email<input name="email" type="email" required={mode === "magic"} maxLength={254} autoComplete="email" /></label>}
        {(mode === "login" || mode === "signup") && <>
          <label>Tên đăng nhập<input name="username" required maxLength={64} autoComplete="username" /></label>
          <label>Mật khẩu<input name="password" type="password" required minLength={mode === "signup" ? 10 : 1} maxLength={128} autoComplete={mode === "signup" ? "new-password" : "current-password"} /></label>
        </>}
        {mode === "recover" && <>
          <label>Tên đăng nhập<input name="username" required maxLength={64} autoComplete="username" /></label>
          <label>Mã khôi phục<input name="recovery_code" required maxLength={64} autoComplete="off" /></label>
          <label>Mật khẩu mới<input name="new_password" type="password" required minLength={10} maxLength={128} autoComplete="new-password" /></label>
        </>}
        {mode !== "magic" && <Turnstile siteKey={turnstileSiteKey} resetKey={challengeAttempt} />}
        {mode === "reset-request" && <label>Email hoặc tên đăng nhập<input name="login" required maxLength={254} autoComplete="username" /></label>}
        <button className="button" disabled={busy}>{busy ? "Đang xử lý…" : mode === "login" ? "Đăng nhập" : mode === "signup" ? "Tạo tài khoản" : mode === "recover" ? "Khôi phục tài khoản" : "Gửi email"}</button>
      </form>}
      {viewer && viewer.kind !== "account" && providers.length > 0 && <div className="action-row">
        {providers.map(({ id, name }) => <form method="post" action={"/api/auth/" + id} key={id}>
          <button className="button secondary" disabled={busy}>Tiếp tục với {name}</button>
        </form>)}
      </div>}
      {notice && <p className="notice" role="status">{notice}</p>}
      {error && <p className="form-error" role="alert">{error}</p>}
      {recovery && <p className="notice">Lưu mã khôi phục ở nơi riêng tư. <code>{recovery}</code></p>}
    </section>
    <section className="panel"><h2>Mua lượt hỏi</h2>
      {viewer?.kind !== "account" ? <p>Đăng nhập trước để xem các gói lượt hỏi.</p> :
      !products.length ? <p>Hiện chưa tải được bảng giá.</p> : <form className="form-stack" onSubmit={checkout}>
        <label>Gói lượt hỏi<select name="product" required>{products.map((product) => {
          const id = product.product_code ?? product.code ?? "";
          return <option value={id} key={id}>{product.label ?? product.name ?? id} · {money(product.amount)}</option>;
        })}</select></label>
        <label className="checkbox"><input type="checkbox" name="adult" required /> Tôi xác nhận đã đủ 18 tuổi.</label>
        <button className="button" disabled={busy}>Tạo mã VietQR</button>
      </form>}
      {order?.payment && <div className="form-stack">
        <p>Nội dung chuyển khoản <strong>{order.payment.content}</strong></p>
        <p>{order.payment.bank_code} · {order.payment.account_number} · {order.payment.account_name}</p>
        <p>Số tiền {money(order.payment.amount)}</p>
        {/^(https:\/\/img\.vietqr\.io\/|https:\/\/qr\.sepay\.vn\/)/.test(order.payment.qr_image_url) &&
          // eslint-disable-next-line @next/next/no-img-element -- Payment returns an allowlisted commercial QR URL.
          <img className="qr" src={order.payment.qr_image_url} alt="Mã QR chuyển khoản" width={200} height={200} referrerPolicy="no-referrer" />}
        <p role="status">Trạng thái {({PENDING:"Chờ thanh toán",PAID:"Đã thanh toán",EXPIRED:"Hết hạn"} as Record<string,string>)[orderStatus] ?? orderStatus}</p>
        <button className="button secondary" disabled={busy} onClick={() => void doAction(async () => {
          const status = await api<Order>("orders/" + order.order_id);
          setOrderStatus(status.status); await refresh();
        })}>Kiểm tra thanh toán</button>
      </div>}
    </section>
  </div>;
}

export function VerifyWorkspace({ token, mode, accountUrl }: { token: string; mode: "verify" | "verify-email" | "reset"; accountUrl: string }) {
  const [status, setStatus] = useState(""), [failed, setFailed] = useState(false), [busy, setBusy] = useState(false), [done, setDone] = useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setBusy(true); setFailed(false);
    const form = new FormData(event.currentTarget);
    try {
      await api("auth/" + mode, "POST", { token, ...(mode === "reset" ? { new_password: form.get("new_password") } : {}) });
      setStatus("Đã xác nhận."); setDone(true); window.history.replaceState(null, "", window.location.pathname);
    } catch (error) { setFailed(true); setStatus(message(error)); /* catch-ok: browser code; shown to the user */ } finally { setBusy(false); }
  }
  return <section className="panel">{!token ? <p>Liên kết thiếu mã xác nhận.</p> : !done && <form className="form-stack" onSubmit={submit}>
    {mode === "reset" && <label>Mật khẩu mới<input type="password" name="new_password" required minLength={10} maxLength={128} autoComplete="new-password" /></label>}
    <button className="button" disabled={busy}>{busy ? "Đang xác nhận…" : "Xác nhận"}</button>
  </form>}
  {status && <p className={failed ? "form-error" : "notice"} role={failed ? "alert" : "status"}>{status}</p>}
  <div className="action-row"><Link className="button secondary" href={accountUrl}>Tới tài khoản</Link></div></section>;
}
