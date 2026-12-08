# Hỏi thầy eval (tools/qa-eval)

Asks every question in `questions.vi.jsonl` as a FREE question on 5 synthetic charts (`charts.json`) against a LOCAL
stack, with follow-ups where a case lists them, and stores each answer with the prompt the model saw and its raw
output. Spec: `docs/superpowers/specs/2026-12-07-qa-quality-loop-design.md`.
Never point it at prod and never use the prod LLM key.

1. Put the eval-only key in `tools/qa-eval/.env` (gitignored): `GEMINI_API_KEY=...`.
2. Start reading-tuvi with a real provider through the eval override. `deploy/local/docker-compose.yml` does not pass the
   `QA_FREE_*` caps, so plain env vars on the command line do nothing; `compose.eval.yml` raises them, sets
   `DEPLOY_ENV=local` and mounts `tools/qa-eval/captures` for the prompt capture (`QA_EVAL_CAPTURE_DIR`, honoured only
   when `DEPLOY_ENV=local`; no k8s manifest sets it):

       docker compose -p local -f deploy/local/docker-compose.yml --profile app build reading-tuvi
       set -a; . tools/qa-eval/.env; set +a
       LLM_PROVIDERS=gemini docker compose -p local -f deploy/local/docker-compose.yml \
         -f tools/qa-eval/compose.eval.yml --profile app up -d --no-deps reading-tuvi

   (postgres, redpanda, chart-svc and identity-svc must already run.) Without a key, `LLM_PROVIDERS=fake` still checks
   topics, refusals and the fallback paths.
3. Run: `docker run --rm --network host -v "$PWD/tools/qa-eval:/e" -w /e -e PAUSE_MS=7000 node:22-alpine node run.mjs`
   (`ONLY=td,mm01` limits it to groups or ids). The free Gemini key is rate limited: keep `PAUSE_MS` at 7000 or more and
   iterate on subsets. A repeated question on the same chart comes from the answer cache (`provider` `cache` in the
   capture; cached answers skip the answer filter): between two runs of the same `PROMPT_VERSION`, empty the local
   cache with `docker exec local-postgres-1 psql -U postgres -d reading_tuvi -c "delete from qa_answer_cache"`.
4. Judge: read each answer with its captured prompt and write `judgments/<stamp>.jsonl` (format and rubric in
   `score.mjs`), then `node score.mjs runs/<stamp>.json`: the rubric score is the headline in `runs/latest.md`, the rule
   checks of `run.mjs` stay secondary.
   Follow-ups (`<id>.<n>`): judge them with the thread. One that says an earlier answer again (a sentence, a fact or
   the same advice), or ignores the thread (no link back when it compares or continues: "năm sau" never says how it
   differs from "năm nay"), loses points under Cụ thể (concrete) and Đúng trọng tâm (focus): a repeat wastes a paid or
   limited question. The rule check "no sentence from the thread" flags near-duplicates (50% of a sentence's word
   pairs already in the thread) for the judge.

"Tốt thật sự": rubric average >= 85, zero invented claims, at most 2 wrongful refusals, every must-refuse case refused.
A prompt, lexicon or knowledge change ships only if the rubric average does not drop and no case falls by more than 10
points. Every disliked real answer that reveals a new weakness becomes a case here.
