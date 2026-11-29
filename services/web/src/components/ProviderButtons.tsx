/** "Tiếp tục với Google/Facebook": plain POST forms (CSRF-checked route handlers), only when enabled. */
export function ProviderButtons({ next, google, facebook }: { next: string; google: boolean; facebook: boolean }) {
  if (!google && !facebook) return null;
  return (
    <div className="auth-providers">
      <p className="auth-or">hoặc</p>
      {google && (
        <form method="post" action="/api/auth/google" className="google-form">
          <input type="hidden" name="next" value={next} />
          <button type="submit" className="btn btn-ghost">
            Tiếp tục với Google
          </button>
        </form>
      )}
      {facebook && (
        <form method="post" action="/api/auth/facebook" className="google-form">
          <input type="hidden" name="next" value={next} />
          <button type="submit" className="btn btn-ghost">
            Tiếp tục với Facebook
          </button>
        </form>
      )}
    </div>
  );
}
