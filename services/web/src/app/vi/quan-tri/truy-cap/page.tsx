import type { Metadata } from "next";
import { formatCount, formatShare } from "@platform/web-core/adminFormat";
import { BarList } from "@platform/web-core/ui/BarList";
import { LineChart } from "@platform/web-core/ui/LineChart";
import { StatCard } from "@platform/web-core/ui/StatCard";
import { settle, traffic } from "@/lib/adminStats";
import { AdminFrame } from "../AdminFrame";
import { ChartError, d30, parts } from "../ConsoleParts";
import { requireAdmin } from "../admin";
import { deviceLabel, pathLabel, sourceLabel } from "../consoleLabels";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Truy cập · Quản trị", robots: { index: false, follow: false } };

const DEVICES = ["mobile", "desktop", "tablet"] as const;

/** Visits counted by the site itself (no third-party script, no cookie): views, daily visitors, pages, sources, devices. */
export default async function AdminTrafficPage() {
  await requireAdmin();
  const tr = await settle(traffic(), "admin-traffic");

  return (
    <AdminFrame current="traffic" title="Truy cập">
      <p className="adm-sub">
        Web tự đếm, không dùng script bên ngoài hay cookie theo dõi. Khách được nhận ra trong một ngày bằng một mã băm đổi mỗi ngày, nên số khách
        là lượt khách/ngày cộng dồn. Trang quản trị không được đếm.
      </p>
      {!tr.ok ? (
        <p className="adm-error" role="alert">
          {tr.error}
        </p>
      ) : (
        <>
          <section className="kpis" aria-label="Chỉ số truy cập">
            <StatCard
              label="Lượt xem"
              value={formatCount(tr.data.views.d30)}
              caption="30 ngày"
              delta={d30(tr.data.views)}
              parts={parts(tr.data.views, formatCount, true)}
            />
            <StatCard
              label="Lượt khách/ngày cộng dồn"
              value={formatCount(tr.data.visitors.d30)}
              caption="30 ngày"
              delta={d30(tr.data.visitors)}
              parts={parts(tr.data.visitors)}
            />
            <StatCard
              label="Trang mỗi lượt khách"
              value={tr.data.visitors.d30 > 0 ? (tr.data.views.d30 / tr.data.visitors.d30).toFixed(1).replace(".", ",") : "—"}
              caption="30 ngày"
            />
          </section>

          <div className="adm-grid">
            <section className="adm-card adm-span">
              {tr.data.series.views.length ? (
                <LineChart
                  title="Lượt xem và khách mỗi ngày"
                  series={[
                    { name: "Lượt xem", tone: "gold", points: tr.data.series.views },
                    { name: "Khách", tone: "paper", points: tr.data.series.visitors },
                  ]}
                />
              ) : (
                <ChartError title="Lượt xem và khách mỗi ngày" />
              )}
            </section>
            <section className="adm-card" aria-labelledby="pages-h">
              <h2 id="pages-h" className="adm-h2">
                Trang xem nhiều <span className="adm-note">30 ngày</span>
              </h2>
              <BarList
                label="Trang xem nhiều, 30 ngày"
                empty="Chưa có lượt xem nào."
                rows={tr.data.top_pages_d30.map((p) => ({ label: pathLabel(p.path), value: p.views }))}
              />
            </section>
            <section className="adm-card" aria-labelledby="sources-h">
              <h2 id="sources-h" className="adm-h2">
                Nguồn <span className="adm-note">30 ngày</span>
              </h2>
              <BarList
                label="Nguồn truy cập, 30 ngày"
                tone="jade"
                empty="Chưa có lượt xem nào."
                rows={tr.data.referrers_d30.map((r) => ({ label: sourceLabel(r.referrer), value: r.views }))}
              />
            </section>
            <section className="adm-card" aria-labelledby="devices-h">
              <h2 id="devices-h" className="adm-h2">
                Thiết bị <span className="adm-note">30 ngày</span>
              </h2>
              <BarList
                label="Thiết bị, 30 ngày"
                tone="red"
                rows={DEVICES.map((d) => ({
                  label: deviceLabel(d),
                  value: tr.data.devices_d30[d],
                  note: formatShare(tr.data.devices_d30[d], DEVICES.reduce((s, k) => s + tr.data.devices_d30[k], 0)),
                }))}
              />
            </section>
          </div>
        </>
      )}
    </AdminFrame>
  );
}
