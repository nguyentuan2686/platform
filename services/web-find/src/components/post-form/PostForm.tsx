"use client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState, type FormEvent } from "react";
import { ApiProblem, errorText, getJson, sendJson, uploadImage } from "@/lib/api";
import { useDictionary, useProvinceNames } from "@/lib/catalog";
import { domainBySlug, provinceText, type PostView } from "@/lib/posts";
import { TextField, type SectionProps } from "./Field";
import { ImagePicker } from "./ImagePicker";
import { LocationFields } from "./LocationFields";
import { LostItemForm } from "./LostItemForm";
import {
  emptyValues, fromPost, isDocument, LIMITS, serverErrors, step1Key, toBody, todayVN, validate, type Errors, type FormValues,
} from "./model";
import { PetForm } from "./PetForm";
import { PurposeForm } from "./PurposeForm";
import { RoommateForm } from "./RoommateForm";

const sections = { LOST_ITEM: LostItemForm, PET: PetForm, PURPOSE: PurposeForm, ROOMMATE: RoommateForm };

const CHECK_FIELDS = "Kiểm tra lại các mục được đánh dấu.";
export const AGE_ADULT_ONLY = "Mảng này dành cho người từ 18 tuổi";
export const AGE_MINOR_PURPOSE = "Bạn 16–17 tuổi chỉ đăng được học nhóm và hoạt động";
export const RATE_LIMITED = "Bạn đã đăng 5 tin hôm nay, hãy thử lại ngày mai";

type Phase = "loading" | "anon" | "ready" | "failed";

/**
 * Two-step posting form for one domain: step 1 the required fields, step 2 the optional ones and
 * photos ("Bỏ qua" posts without them). With `editId` it loads the owner's post and PUTs it.
 * Values live in React state (onSubmit, no form action), so a failed submit keeps everything typed.
 */
export function PostForm({ slug, editId }: { slug: string; editId?: string }) {
  const info = domainBySlug(slug)!;
  const domain = info.domain;
  const Section = sections[domain];
  const router = useRouter();
  const { dictionary, error: dictionaryError } = useDictionary();
  const here = `/dang-tin/${slug}${editId ? `?sua=${editId}` : ""}`;

  const [phase, setPhase] = useState<Phase>("loading");
  const [age, setAge] = useState<number>();
  const [values, setValues] = useState<FormValues>(() => emptyValues(domain));
  const [step, setStep] = useState<1 | 2>(1);
  const [errors, setErrors] = useState<Errors>({});
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);
  const [postId, setPostId] = useState(editId);
  const [existing, setExisting] = useState<{ id: string }[]>([]);
  const [files, setFiles] = useState<File[]>([]);
  const [imageError, setImageError] = useState("");
  const [uploadFailed, setUploadFailed] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    (async () => {
      try {
        const profile = await getJson<{ age: number }>("profile", controller.signal);
        setAge(profile.age);
        if (editId) {
          const post = await getJson<PostView>("posts/" + editId, controller.signal);
          if (!post.mine || post.domain !== domain) { setFormError("Bạn không sửa được tin này."); setPhase("failed"); return; }
          setValues(fromPost(post));
          setExisting(post.images ?? []);
        }
        setPhase("ready");
      } catch (failure) {
        // catch-ok: browser code; the problem is shown or turned into a redirect to the profile page
        if (controller.signal.aborted) return;
        if (failure instanceof ApiProblem && failure.reason === "profile_missing") {
          router.replace("/ho-so?next=" + encodeURIComponent(here));
          return;
        }
        if (failure instanceof ApiProblem && (failure.status === 401 || failure.reason === "account_required")) { setPhase("anon"); return; }
        setFormError(errorText(failure));
        setPhase("failed");
      }
    })();
    return () => controller.abort();
  }, [editId, domain, here, router]);

  // Edit mode: province names of the stored codes, shown like "Vĩnh Phúc (nay thuộc Phú Thọ)".
  const names = useProvinceNames([values.provinceNew, values.provinceOld, values.hometown].filter(Boolean));
  const provinceName = values.provinceName
    || (values.provinceNew ? provinceText({ province_new: values.provinceNew, province_old: values.provinceOld || undefined }, names) : "");
  const hometownName = values.hometownName || (values.hometown ? names.get(values.hometown) ?? "" : "");
  const shown = { ...values, provinceName, hometownName };

  const set = (patch: Partial<FormValues>) => {
    setValues((previous) => ({ ...previous, ...patch }));
    setErrors((previous) => {
      const next = { ...previous };
      for (const key of Object.keys(patch)) {
        delete next[key];
        if (key.startsWith("province")) delete next.province;
        if (key === "lat" || key === "lng") delete next.location;
      }
      return next;
    });
  };

  const today = todayVN();
  const document = domain === "LOST_ITEM" && isDocument(dictionary, values.category);

  function showErrors(found: Errors) {
    setErrors(found);
    setFormError(CHECK_FIELDS);
    if (Object.keys(found).some((key) => step1Key(domain, key))) setStep(1);
  }

  function next() {
    const found = validate(domain, values, { step: 1, today });
    if (Object.keys(found).length) { showErrors(found); return; }
    setErrors({}); setFormError(""); setStep(2);
  }

  function explain(failure: unknown) {
    if (!(failure instanceof ApiProblem)) { setFormError(errorText(failure)); return; }
    if (failure.reason === "profile_missing") { router.replace("/ho-so?next=" + encodeURIComponent(here)); return; }
    if (failure.reason === "age_restricted") {
      setFormError(age !== undefined && age < 18 && domain === "PURPOSE" ? AGE_MINOR_PURPOSE : AGE_ADULT_ONLY);
      return;
    }
    if (failure.reason === "rate_limited") { setFormError(RATE_LIMITED); return; }
    const found = serverErrors(failure.errors);
    if (Object.keys(found).length) showErrors(found);
    else setFormError(failure.message);
  }

  /** Uploads the chosen photos one by one; stops at the first refusal and keeps the rest for a retry. */
  async function upload(id: string, pending: File[]) {
    let left = pending;
    for (const file of pending) {
      try {
        const image = await uploadImage(id, file);
        left = left.slice(1);
        setFiles(left);
        setExisting((previous) => [...previous, image]);
      } catch (failure) {
        // catch-ok: browser code; the refusal is shown next to the photos and the post itself is already saved
        setImageError(errorText(failure));
        return false;
      }
    }
    return true;
  }

  async function submit(skipOptional: boolean) {
    const found = validate(domain, values, { step: skipOptional ? 1 : 2, today, document });
    if (Object.keys(found).length) { showErrors(found); return; }
    setBusy(true); setErrors({}); setFormError(""); setImageError(""); setUploadFailed(false);
    try {
      const body = toBody(domain, values, { skipOptional, document });
      let id = postId;
      if (id) {
        await sendJson("posts/" + id, "PUT", body);
      } else {
        id = (await sendJson<{ id: string }>("posts", "POST", body)).id;
        setPostId(id);
      }
      const pending = skipOptional || document ? [] : files;
      if (!(await upload(id, pending))) { setUploadFailed(true); return; }
      router.push("/tin/" + id);
    } catch (failure) {
      // catch-ok: browser code; the problem is shown in Vietnamese next to the fields or above the buttons
      explain(failure);
    } finally {
      setBusy(false);
    }
  }

  async function deleteImage(imageId: string) {
    if (!postId) return;
    setImageError("");
    try {
      await sendJson(`posts/${postId}/images/${imageId}`, "DELETE");
      setExisting((previous) => previous.filter((i) => i.id !== imageId));
    } catch (failure) {
      // catch-ok: browser code; the error is shown next to the photos
      setImageError(errorText(failure));
    }
  }

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (step === 1) next(); else void submit(false);
  }

  const title = `${editId ? "Sửa tin" : "Đăng tin"}: ${info.label}`;
  if (phase !== "ready") {
    return <section className="panel">
      <h1>{title}</h1>
      {phase === "loading" && <p role="status">Đang tải…</p>}
      {phase === "anon" && <p>Bạn cần <Link href="/dang-nhap">đăng nhập</Link> hoặc <Link href="/dang-ky">tạo tài khoản</Link> để đăng tin.</p>}
      {phase === "failed" && <p className="form-error" role="alert">{formError}</p>}
    </section>;
  }

  const props: SectionProps = { step, values: shown, set, errors, dictionary, editing: !!editId };
  return <section className="panel post-form">
    <h1>{title}</h1>
    <ol className="steps" aria-label="Các bước">
      <li aria-current={step === 1 ? "step" : undefined}>Thông tin chính</li>
      <li aria-current={step === 2 ? "step" : undefined}>Thêm chi tiết</li>
    </ol>
    {dictionaryError !== undefined && <p className="form-error">Chưa tải được danh mục. Hãy tải lại trang.</p>}
    <form className="form-stack" noValidate onSubmit={onSubmit}>
      <h2>{step === 1 ? "Bước 1/2: Thông tin chính" : "Bước 2/2: Thêm chi tiết (không bắt buộc)"}</h2>
      <Section {...props} />
      {step === 1 && <LocationFields part="required" values={shown} set={set} errors={errors} />}
      {step === 2 && <>
        <TextField label="Tiêu đề" name="title" hint="Để trống để tự tạo tiêu đề." maxLength={LIMITS.title} values={shown} set={set} errors={errors} />
        <div className="field">
          <label htmlFor="post-description">Mô tả</label>
          <textarea id="post-description" rows={5} maxLength={LIMITS.description} value={values.description}
            onChange={(e) => set({ description: e.target.value })}
            {...(errors.description ? { "aria-invalid": true, "aria-describedby": "post-description-error" } : {})} />
          {errors.description && <p id="post-description-error" className="field-error">{errors.description}</p>}
        </div>
        <LocationFields part="optional" values={shown} set={set} errors={errors} />
        {document
          ? existing.length > 0 && <p className="muted">Tin giấy tờ không đăng ảnh; hãy xóa các ảnh cũ bên dưới.</p>
          : null}
        {(!document || existing.length > 0) &&
          <ImagePicker existing={existing} onDelete={deleteImage} files={document ? [] : files} setFiles={setFiles}
            error={imageError} canAdd={!document} />}
      </>}
      {formError && <p className="form-error" role="alert">{formError}</p>}
      {uploadFailed && postId && <p className="notice" role="status">
        Tin đã được lưu nhưng còn ảnh chưa tải lên. Bạn có thể thử lại hoặc <Link href={`/tin/${postId}`}>xem tin</Link>.
      </p>}
      <div className="action-row">
        {/* Fixed keyed slots: React must never turn the clicked "Quay lại" (type=button) into the step-1 submit
            button during the click, or the browser then submits the form and jumps straight back to step 2. */}
        {step === 2 && <button key="back" type="button" className="button secondary" disabled={busy}
          onClick={() => { setStep(1); setFormError(""); }}>Quay lại</button>}
        {step === 2 && !postId && <button key="skip" type="button" className="button secondary" disabled={busy}
          onClick={() => void submit(true)}>Bỏ qua</button>}
        {step === 1
          ? <button key="next" type="submit" className="button" disabled={busy}>Tiếp tục</button>
          : <button key="save" type="submit" className="button" disabled={busy}>{busy ? "Đang lưu…" : postId ? "Lưu thay đổi" : "Đăng tin"}</button>}
      </div>
    </form>
  </section>;
}
