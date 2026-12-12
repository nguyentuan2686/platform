# llm-core: thư viện LLM gateway dùng chung

Ngày: 2026-12-10. Trạng thái: đã duyệt (chủ dự án duyệt trước, Claude tự duyệt).

## 1. Mục tiêu

Tách LLM gateway khỏi `libs/java/reading-core` thành thư viện `libs/java/llm-core`. Mọi app Java trên platform (không chỉ luận giải) gọi LLM qua cùng provider, thứ tự fallback, ngân sách, giới hạn và metric. Không đổi hành vi: cùng env var, cùng thứ tự provider, cùng tên metric và nhãn, cùng dòng log, cùng bảng DB. `PROMPT_VERSION` giữ nguyên.

## 2. Ranh giới module

Chuyển sang `llm-core` (hạ tầng LLM chung):

| Lớp | Gói cũ | Gói mới |
|---|---|---|
| `LlmMessage`, `LlmRequest`, `LlmCompletion`, `LlmTier`, `PaidPricing`, `LlmRateLimitedException`, `LlmUnavailableException`, `AllProvidersExhaustedException` | `reading.core.application.llm` | `dev.platform.llm.domain` |
| `LlmGateway`, `LlmProviderPort`, `LlmUsagePort`, `LlmMetricsPort` | `reading.core.application.llm` | `dev.platform.llm.application` |
| `AnthropicLlmAdapter`, `AnthropicSettings`, `OpenAiCompatibleLlmAdapter`, `OpenAiCompatibleSettings` | `reading.core.adapter.out.llm` | `dev.platform.llm.adapter.out.provider` |
| `OtelLlmMetricsAdapter` | `reading.core.adapter.out.llm` | `dev.platform.llm.adapter.out.metrics` |
| `JdbcLlmUsage` | `reading.core.adapter.out.persistence` | `dev.platform.llm.adapter.out.persistence` |
| Đọc env `LLM_PROVIDERS`, `GROQ_*`, `GEMINI_*`, `OPENROUTER_*`, `CEREBRAS_*`, `LLM_PAID_*`, `ANTHROPIC_*`, `LLM_TIMEOUT`, `LLM_RATE_LIMIT_BACKOFF` | `reading-tuvi` `LlmConfiguration` | `dev.platform.llm.adapter.config.LlmProviderCatalog` + `LlmAutoConfiguration` |

Mới trong `llm-core`: `InMemoryLlmUsage` (service không có DB, một replica), `EchoLlmProvider` (provider `fake` mặc định, không gọi mạng), `CustomLlmProvider` (app đăng ký provider riêng theo id), `LlmProviders`, `LlmPricing`.

Ở lại `reading-core` / service (miền luận giải và Q&A): `QaPipeline`, dựng prompt, `PromptCodec`, bộ lọc câu trả lời, `QaCapturePort` (lưu prompt, 2026-12-08), hạn mức FREE (`QaSettings`, `qa_free_call`, `model_called`), thử lại (`QaRetryUseCase`), bảng Q&A. `FakeLlmProvider` của reading-tuvi (đọc prompt tiếng Việt) ở lại reading-tuvi và đăng ký làm provider `fake` qua `CustomLlmProvider`. reading-astro giữ nguyên cách tự dựng gateway từ `QA_*` (chỉ đổi import).

Điểm dính còn lại, giữ có chủ ý: `LlmMetricsPort.answer` / `LlmGateway.recordAnswer` ghi counter `qa.answers`. Giữ trong llm-core để metric `qa_answers_total{provider,result}` y hệt (cùng instrument, cùng meter). App mới không cần gọi.

Phụ thuộc: `reading-core -> llm-core`. ArchUnit trong llm-core: không lớp nào phụ thuộc `dev.platform.reading..`; `domain` không import Spring, Jakarta, Jackson; `domain`/`application` không phụ thuộc `adapter`; không `@Autowired` trên field.

## 3. Public API

```java
// application
LlmCompletion LlmGateway.complete(LlmRequest)          // đi lần lượt provider; hết thì AllProvidersExhaustedException
void LlmGateway.recordAnswer(String provider, String result)
interface LlmProviderPort { id(); paid(); dailyRequestLimit(); servesFreeTier(); complete(LlmRequest); }
interface LlmUsagePort   // trạng thái dùng chung giữa replica
interface LlmMetricsPort // counter, NONE cho test
// domain
record LlmRequest(List<LlmMessage> messages, int maxTokens, double temperature, LlmTier tier)
record LlmCompletion(text, provider, promptTokens, completionTokens, cacheWriteTokens, cacheReadTokens)
// adapter.config
record CustomLlmProvider(String id, Supplier<LlmProviderPort> factory)  // bean: ghi đè id dựng sẵn
LlmProviderCatalog.providers(Environment, Map<String, Supplier<LlmProviderPort>>) / .pricing(Environment)
```

Service mới: thêm dependency `dev.platform:llm-core`, đặt `PLATFORM_LLM_ENABLED=true` (`platform.llm.enabled`) và các env như reading-tuvi. Có `JdbcTemplate` thì dùng `JdbcLlmUsage` (cần hai bảng ở §5), không có thì `InMemoryLlmUsage` kèm log WARN. Mọi bean `@ConditionalOnMissingBean`. Auto-configuration chỉ bật khi đặt cờ, nên reading-astro (có llm-core qua reading-core) không đổi.

## 4. Cấu hình

Giữ nguyên tên và mặc định mọi env var hiện có (xem `docs/runbooks/llm-gateway.md`). Mặc định `LLM_PROVIDERS=fake`. Thêm một cờ: `platform.llm.enabled` (env `PLATFORM_LLM_ENABLED`), reading-tuvi đặt `true` trong `application.yml`, nên prod không cần đổi config.

## 5. Bảng DB

Không chuyển migration. `llm_usage` và `llm_provider_state` ở lại trong Flyway của từng service (reading-tuvi `V3__llm_usage.sql`, reading-astro `V2__qa.sql`); llm-core không chạy Flyway. Lý do: chuyển migration sang lịch sử riêng (như outbox của platform-starter) phải baseline trên DB prod đã có bảng, rủi ro mất dữ liệu không đáng. `JdbcLlmUsage` chạy cùng câu SQL như trước. Service mới chép DDL trong Javadoc của `JdbcLlmUsage` vào migration của mình.

## 6. Metric, log, trace

- Metric: `OtelLlmMetricsAdapter` giữ nguyên tên instrument (`llm.calls`, `llm.skips`, `llm.tokens`, `llm.cost.micro_usd`, `qa.answers`, `llm.budget.micro_usd`), nhãn và meter `PlatformMeter.of(otel)` (scope `dev.platform.starter`). Gateway của reading-astro vẫn không có metric như trước.
- Log: không đổi chuỗi nào (`llm completed provider=... latency_ms=...`, `llm provider rate limited ...`, `llm provider {} disabled: no api key`, `no llm provider enabled ...`). Định dạng JSON của platform không in tên logger, nên đổi gói không đổi dòng log.
- Trace: llm-core không tạo span; provider vẫn dùng `RestClient.builder()` với `JdkClientHttpRequestFactory` như cũ, nên agent OTel vẫn instrument như trước.

## 7. CI và image

`ci.yml` lọc theo `libs/java/**` cho mọi service Java, nên đổi llm-core đã kích hoạt build, test và image của reading-tuvi, reading-astro và các service khác; các job chạy `mvn -pl <service> -am verify` nên llm-core được build và test. Mọi Dockerfile Java chép pom của từng module reactor: thêm dòng `COPY libs/java/llm-core/pom.xml`, và xóa `libs/java/*/target` thay vì liệt kê từng thư viện. `scripts/new-service.sh` thêm `llm-core` vào tên dành riêng; test của script liệt kê module mới.

## 8. Rủi ro

- Bean wiring của reading-tuvi đổi (auto-configuration thay `LlmConfiguration`): test context bao gồm thứ tự provider, giá, backoff, `fake` của tuvi; `JdbcLlmUsage` được chọn khi có `JdbcTemplate`.
- Không đổi env var, bảng hay metric, nên rollback chỉ là revert commit.
