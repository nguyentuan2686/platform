import Link from "next/link";
import { DeleteRelative, RelativeForm, RenameRelativeForm } from "@/components/RelativeForm";
import type { Relation, Relative } from "@/lib/identity";
import { GENDER_LABELS } from "@/lib/labels";
import { MAX_RELATIVES, RELATION_LABEL, relativeSummary } from "@/lib/relatives";

function RelativeItem({ r }: { r: Relative }) {
  const { date, time } = relativeSummary(r.birth);
  const head = `rel-${r.id}`;
  return (
    <article className="profile relative" aria-labelledby={head}>
      <h3 id={head} className="nm">
        {r.label}
      </h3>
      <dl className="kv">
        <dt>Quan hệ</dt>
        <dd>{RELATION_LABEL[r.relation]}</dd>
        <dt>Giới tính</dt>
        <dd>{GENDER_LABELS[r.birth.gender]}</dd>
        <dt>Sinh</dt>
        <dd>
          {date} lúc {time} (dương lịch)
        </dd>
      </dl>
      <p className="profile-actions">
        <Link href={`/vi/la-so?nguoi=${r.id}`} className="tag" aria-label={`Xem lá số của ${r.label}`}>
          Xem lá số
        </Link>
      </p>
      {r.locked ? (
        <>
          <p className="lock">Đã khóa sau câu hỏi đầu tiên. Ngày giờ sinh và quan hệ giữ nguyên, tên gọi vẫn đổi được.</p>
          <details className="relative-edit">
            <summary>Đổi tên gọi</summary>
            <RenameRelativeForm relative={r} />
          </details>
        </>
      ) : (
        <div className="account-actions">
          <details className="relative-edit">
            <summary>Sửa thông tin</summary>
            <RelativeForm relative={r} />
          </details>
          <DeleteRelative relative={r} />
        </div>
      )}
    </article>
  );
}

/**
 * "Người thân" on the account page: at most 2 saved relatives, each with its chart link. A locked one
 * (asked about once) keeps its birth and relation and cannot be deleted; only its Tên gọi changes.
 * `relatives` is null when identity could not list them (the rest of the page still shows).
 */
export function RelativesCard({
  relatives,
  notice,
  add,
}: {
  relatives: Relative[] | null;
  notice?: "locked";
  /** From the ask page ("Thêm thông tin"): open the add form on this relation, then go back to `next`. */
  add?: { relation: Relation | null; next: "/vi/hoi" };
}) {
  return (
    <section className="relatives" aria-labelledby="relatives-title">
      <h2 id="relatives-title" className="relatives-h">
        Người thân
      </h2>
      <p className="fine">Lưu tối đa {MAX_RELATIVES} người thân để xem lá số của họ, miễn phí. Hỏi thầy cho người thân dùng gói Gia đình.</p>
      {notice === "locked" && (
        <p role="alert" className="form-alert">
          Người thân này đã khóa sau câu hỏi đầu tiên nên không xóa được.
        </p>
      )}
      {relatives === null ? (
        <p className="fine">Chưa tải được danh sách người thân. Con thử lại sau ít phút nhé.</p>
      ) : (
        <>
          {relatives.length > 0 && (
            <ul className="relative-list">
              {relatives.map((r) => (
                <li key={r.id}>
                  <RelativeItem r={r} />
                </li>
              ))}
            </ul>
          )}
          {relatives.length < MAX_RELATIVES && (
            // keyed by the count: a saved relative closes and empties the form
            <details key={relatives.length} className="relative-add" open={add ? true : undefined}>
              <summary>Thêm người thân</summary>
              <RelativeForm initialRelation={add?.relation ?? undefined} next={add?.next} />
            </details>
          )}
        </>
      )}
    </section>
  );
}
