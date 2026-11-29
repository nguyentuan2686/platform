import { unlinkAction } from "@/app/vi/tai-khoan/actions";
import { AddCredentialForm, ChangePasswordForm, DisplayNameForm, EmailForm, RegenerateCodeForm } from "@/components/AccountSecurity";
import type { LoginMethods, LoginProvider } from "@/lib/identity";

const NAMES: Record<LoginProvider, string> = { google: "Google", facebook: "Facebook" };

const NOTICE: Record<string, string> = {
  google: "Đã liên kết Google.",
  facebook: "Đã liên kết Facebook.",
  "lien-ket": "Chưa liên kết được, con thử lại nhé.",
  "lien-ket-da-dung": "Tài khoản này đã gắn với một tài khoản khác ở trang này, nên không liên kết được.",
  "lien-ket-da-co": "Tài khoản đã có một liên kết cùng loại. Gỡ liên kết cũ trước nhé.",
  "cach-cuoi": "Đây là cách đăng nhập duy nhất còn lại, nên chưa gỡ được.",
  "mat-khau-moi": "Đã đặt mật khẩu mới.",
};

/**
 * "Cách đăng nhập" on the account page: username/password, email, Google and Facebook with
 * link/unlink, and the password settings. `notice` is a key of a one-line message.
 */
export function LoginMethodsSection(props: {
  methods: LoginMethods | null;
  providers: Record<LoginProvider, boolean>;
  emailEnabled: boolean;
  notice?: string;
  displayName: string;
}) {
  const { methods, providers, emailEnabled } = props;
  const notice = props.notice ? NOTICE[props.notice] : undefined;
  return (
    <section className="auth-methods" aria-labelledby="auth-methods-h">
      <DisplayNameForm current={props.displayName} />
      <h2 id="auth-methods-h">Cách đăng nhập</h2>
      {notice && (
        <p role="status" className="auth-note">
          {notice}
        </p>
      )}
      {!methods ? (
        <p className="fine">Chưa tải được, con thử lại sau.</p>
      ) : (
        <>
          <div className="list-item">
            <div>
              <div className="t">Tên đăng nhập</div>
              <div className="s">{methods.username ?? "Chưa có"}</div>
            </div>
          </div>
          {(methods.email_masked || methods.pending_email_masked) && (
            <div className="list-item">
              <div>
                <div className="t">Email</div>
                <div className="s">
                  {methods.email_masked ?? `${methods.pending_email_masked} (chờ xác minh)`}
                </div>
              </div>
            </div>
          )}
          {(Object.keys(NAMES) as LoginProvider[]).map((p) => {
            const linked = methods.identities.some((i) => i.provider === p);
            if (!linked && !providers[p]) return null;
            return (
              <div className="list-item" key={p}>
                <div>
                  <div className="t">{NAMES[p]}</div>
                  <div className="s">{linked ? "Đã liên kết" : "Chưa liên kết"}</div>
                </div>
                {linked ? (
                  <form action={unlinkAction}>
                    <input type="hidden" name="provider" value={p} />
                    <button type="submit" className="tag">
                      Gỡ liên kết
                    </button>
                  </form>
                ) : (
                  <form method="post" action={`/api/auth/link/${p}`}>
                    <button type="submit" className="tag">
                      Liên kết {NAMES[p]}
                    </button>
                  </form>
                )}
              </div>
            );
          })}
          {methods.has_password ? (
            <>
              <ChangePasswordForm />
              <RegenerateCodeForm />
              {emailEnabled && <EmailForm label={methods.email_masked ? "Đổi email" : "Thêm email"} />}
            </>
          ) : (
            <AddCredentialForm />
          )}
        </>
      )}
    </section>
  );
}
