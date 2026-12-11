package dev.platform.reading.tuvi.adapter.in.web;

import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.tuvi.application.usage.Feature;
import dev.platform.reading.tuvi.application.usage.FeatureUseUseCase;
import dev.platform.reading.tuvi.application.year.YearOverviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * The caller's own year in six areas, for the web BFF: {@code X-Internal-Token} (platform filter)
 * and the user's session as {@code Authorization: Bearer}. The birth is read from identity-svc,
 * never sent. Only this year and the next one (400 field {@code year}); 409 {@code no_profile}
 * without a saved chart.
 */
@RestController
public class YearController {

  private final YearOverviewService service;
  private final FeatureUseUseCase featureUse;

  public YearController(YearOverviewService service, FeatureUseUseCase featureUse) {
    this.service = service;
    this.featureUse = featureUse;
  }

  @GetMapping("/tuvi/year/{year}")
  YearOverviewResponse overview(
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @PathVariable("year") String year) {
    String bearer = Bearer.require(authorization);
    if (year == null || !year.matches("\\d{4}")) {
      throw new QaInvalidRequestException("year");
    }
    YearOverviewResponse response =
        YearOverviewResponse.from(service.overview(bearer, Integer.parseInt(year)));
    featureUse.record(Feature.YEAR);
    return response;
  }
}
