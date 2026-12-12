# Admin Q&A review (Hỏi đáp in /vi/quan-tri)

Date: 2026-12-10. Status: approved by the brief (main session), built in `feat/admin-qa-review`.

## Goal

The owner reads what users ask Hỏi thầy and what it answered, rates answers (Tốt / Kém + a note) and sees a small
health header, so he can improve answer quality. He uses his phone and signs in with Google.

## Decisions

1. **Who is admin (web).** `viewer.isAdmin` is true when the account is in `ADMIN_ACCOUNT_IDS` (kept) **or** identity's
   `GET /me/entitlements` answers `admin: true` (`ADMIN_EMAILS` / `ADMIN_USERNAMES` of identity-svc, #118). Decided
   server-side only; the flag never reaches the browser beyond what the page renders. Every server action re-checks.
2. **Where the code lives.** Use case, port and JDBC adapter in `reading-core` (`application.qa.admin`,
   `adapter.out.persistence.JdbcQaAdminRepository`): they only need `qa_reading`/`qa_message` and the cipher, so they are
   site-agnostic. Wired and served only by reading-tuvi (`QaAdminController`); reading-astro does not wire it and has no
   `qa_review` table.
3. **Auth of the admin API.** `/tuvi/admin/**` needs both `X-Internal-Token` (platform filter, unchanged: the path is
   not in `open-paths`) and `X-Admin-Token` equal to `ADMIN_API_TOKEN` (constant-time; closed, 401, when unset), the
   payment-svc pattern. The web sends the admin token only from server code (`callJson(..., { admin: true })`).
   reading-tuvi is a ClusterIP service with no ingress rule (the prod ingress allowlist only has web and the SePay
   webhook), so the API is never public. In k8s reading-tuvi reads `ADMIN_API_TOKEN` from `web-secrets` (same
   namespace, the value the web already sends), so no new sealed secret is needed.
4. **Audit.** The web sends the admin's account id in `X-Admin-Account` (required, `[A-Za-z0-9-]{1,64}`). reading-tuvi
   logs one INFO line per read: `qa admin view reading_id=… admin=…` (detail), `qa admin list admin=… items=… search=…`
   (list) and `qa admin review reading_id=… admin=… rating=…`. Never text, email or birth data.
5. **List.** `GET /tuvi/admin/qa?from&to&topic&source&kind&q&page&size`. `from`/`to` are Vietnam calendar days
   (default the last 7 days, today included; at most 92 days). Newest first, `size` 1–50 (default 20), `page` from 1.
   - `kind`: `free` (kind FREE), `paid` (PAID, not admin), `admin` (`credit_source = 'ADMIN'`).
   - `source` of a reading: its `answer_source` (`llm`, `extractive`, `facts`) when set; else `refused` when it has a
     `refusal_reason`; else `pending` while PENDING/RETRYING; else `failed`. The filter accepts all six.
   - `q`: case- and accent-insensitive substring over the decrypted questions and answers, server-side, inside the
     SQL-filtered window only. At most **2,000** readings (newest first) are scanned, decrypted in chunks of 200; the
     response says `search: {scanned, limit, truncated}`.
   - Item: reading id, created_at, topic, kind, source, provider of the first answer, turns, first question cut to
     160 chars, and the saved rating.
6. **Detail.** `GET /tuvi/admin/qa/{id}`: status, refusal reason code, `prompt_version`, every turn (seq, question,
   answer, source, provider, created_at, answered_at) and the review. Never birth data, chart, chart hash, subject id,
   account id or email. **No prompt**: `prompt_enc` is cleared once a message is answered, so it is almost always empty,
   and it carries the chart facts; not worth an extra exposure.
7. **Prompt version.** New nullable `qa_reading.prompt_version` (V9), written at insert when the repository is built
   with the site's version (reading-tuvi passes `PromptBuilder.PROMPT_VERSION`; reading-astro keeps the old insert).
   Older rows show "không rõ".
8. **Review.** `PUT /tuvi/admin/qa/{id}/review` `{rating: good|bad, note?}` (note ≤ 1,000 chars, trimmed, empty =
   none). Upsert into new `qa_review (reading_id PK → qa_reading ON DELETE CASCADE, rating, note, reviewed_at)`, so
   retention and the user's own "delete history" remove it. 404 for an unknown reading.
9. **Stats header** (`GET /tuvi/admin/qa/stats`): for today (Vietnam day) and the last 7 days, counts by source, total,
   refusal rate, and the average and p95 time from a question being stored to its model answer being stored
   (`qa_message.answered_at - created_at`, providers other than `extractive`/`facts`/`cache`). It includes retry-job
   answers, so p95 is "time to answer", not pure model latency. One Postgres aggregate per window.
10. **Web.** Sub-route `/vi/quan-tri/hoi-dap` (list + stats + filters, GET form so filters live in the URL) and
    `/vi/quan-tri/hoi-dap/[id]` (thread + "Tốt / Kém" + note), with links between them and the payment page. Server
    components call reading-tuvi with the admin token; the review is a server action (`useActionState`; the note and
    rating come back from the action state, per the React 19 rule). Same 404 rule as the payment page. Mobile-first
    single column, existing `admin-*` styles.
11. **Privacy.** One plain paragraph in `/vi/chinh-sach-rieng-tu`: the operator may read questions and answers,
    without birth data, to improve quality; ratings are deleted with the chat.

## Out of scope

Exporting, bulk actions, editing answers, astrology-site review (no `qa_review` there yet).
