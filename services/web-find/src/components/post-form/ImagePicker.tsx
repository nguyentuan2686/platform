"use client";
import { useId, useState, type ChangeEvent } from "react";
import { imageProblem, IMAGE_TYPES, LIMITS } from "./model";

type Props = {
  existing: { id: string }[]; onDelete: (imageId: string) => Promise<void>;
  files: File[]; setFiles: (files: File[]) => void; error?: string; canAdd?: boolean;
};

/**
 * Photos of a post: the stored ones (edit mode, each with "Xóa ảnh N") and the chosen ones, which
 * PostForm uploads after saving. At most 4 in all; each file is checked for type and 10 MB first.
 */
export function ImagePicker({ existing, onDelete, files, setFiles, error, canAdd = true }: Props) {
  const id = useId();
  const [problem, setProblem] = useState("");
  const [deleting, setDeleting] = useState("");
  const room = LIMITS.images - existing.length - files.length;

  function choose(event: ChangeEvent<HTMLInputElement>) {
    const chosen = Array.from(event.target.files ?? []);
    event.target.value = "";
    const accepted: File[] = [];
    let message = "";
    for (const file of chosen) {
      const why = imageProblem(file);
      if (why) message = why;
      else if (accepted.length >= room) message = "Tối đa 4 ảnh cho một tin.";
      else accepted.push(file);
    }
    setProblem(message);
    if (accepted.length) setFiles([...files, ...accepted]);
  }

  async function remove(imageId: string) {
    setDeleting(imageId);
    try {
      await onDelete(imageId);
    } finally {
      setDeleting("");
    }
  }

  const shown = problem || error;
  return <fieldset className="field-group images">
    <legend>Ảnh</legend>
    {existing.length > 0 && <ul className="image-list">
      {existing.map((image, i) => <li key={image.id}>
        {/* eslint-disable-next-line @next/next/no-img-element -- BFF image route, already resized by find-svc */}
        <img src={`/api/images/${image.id}`} alt={`Ảnh ${i + 1}`} width={96} height={96} />
        <button type="button" className="link-button" disabled={deleting === image.id} onClick={() => void remove(image.id)}>Xóa ảnh {i + 1}</button>
      </li>)}
    </ul>}
    {files.length > 0 && <ul className="image-list">
      {files.map((file, i) => <li key={`${file.name}-${i}`}>
        <span>{file.name}</span>
        <button type="button" className="link-button" aria-label={`Bỏ ảnh ${file.name}`}
          onClick={() => setFiles(files.filter((_, j) => j !== i))}>Bỏ</button>
      </li>)}
    </ul>}
    {!canAdd ? null : room > 0
      ? <div className="field">
        <label htmlFor={id}>Thêm ảnh (tối đa 4, mỗi ảnh đến 10 MB)</label>
        <input id={id} type="file" accept={IMAGE_TYPES.join(",")} multiple onChange={choose}
          {...(shown ? { "aria-invalid": true, "aria-describedby": id + "-error" } : {})} />
      </div>
      : <p className="muted">Đã đủ 4 ảnh.</p>}
    {shown && <p id={id + "-error"} className="field-error">{shown}</p>}
  </fieldset>;
}
