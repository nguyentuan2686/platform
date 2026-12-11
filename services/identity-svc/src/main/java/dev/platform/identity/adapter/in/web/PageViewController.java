package dev.platform.identity.adapter.in.web;

import dev.platform.identity.application.PageViewUseCase;
import dev.platform.identity.application.PageViewUseCase.PageViewRow;
import dev.platform.identity.application.PageViewUseCase.VisitorRow;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Page-view batches flushed by web (guarded by {@code X-Internal-Token} only: web is the only
 * caller). Answers 204; a broken rule is a 400 naming the field, never echoing the value.
 */
@RestController
public class PageViewController {

  private final PageViewUseCase pageViews;

  public PageViewController(PageViewUseCase pageViews) {
    this.pageViews = pageViews;
  }

  public record ViewItem(
      LocalDate day, String path, String referrer, String device, Integer count) {}

  public record VisitorItem(LocalDate day, String hash) {}

  public record PageViewBatch(String site, List<ViewItem> views, List<VisitorItem> visitors) {}

  @PostMapping("/internal/page-views")
  ResponseEntity<Void> record(@RequestBody PageViewBatch batch) {
    List<PageViewRow> views =
        batch.views() == null
            ? null
            : batch.views().stream()
                .map(
                    v ->
                        v == null
                            ? new PageViewRow(null, null, null, null, 0)
                            : new PageViewRow(
                                v.day(),
                                v.path(),
                                v.referrer(),
                                v.device(),
                                v.count() == null ? 0 : v.count()))
                .toList();
    List<VisitorRow> visitors =
        batch.visitors() == null
            ? null
            : batch.visitors().stream()
                .map(
                    v -> v == null ? new VisitorRow(null, null) : new VisitorRow(v.day(), v.hash()))
                .toList();
    pageViews.record(AdminStatsController.site(batch.site()), views, visitors);
    return ResponseEntity.noContent().build();
  }
}
