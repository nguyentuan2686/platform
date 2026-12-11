package dev.platform.reading.tuvi.adapter.in.web;

import dev.platform.reading.tuvi.application.BasicReadingUseCase;
import dev.platform.reading.tuvi.application.TodayUseCase;
import dev.platform.reading.tuvi.application.usage.Feature;
import dev.platform.reading.tuvi.application.usage.FeatureUseUseCase;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReadingController {

  private final BasicReadingUseCase basic;
  private final TodayUseCase today;
  private final FeatureUseUseCase featureUse;

  public ReadingController(
      BasicReadingUseCase basic, TodayUseCase today, FeatureUseUseCase featureUse) {
    this.basic = basic;
    this.today = today;
    this.featureUse = featureUse;
  }

  @PostMapping("/tuvi/readings/basic")
  BasicReadingResponse basic(@RequestBody BirthRequest request) {
    BasicReadingResponse response = BasicReadingResponse.from(basic.basic(request.toBirth()));
    featureUse.record(Feature.CHART);
    return response;
  }

  @PostMapping("/tuvi/readings/today")
  TodayResponse today(@Valid @RequestBody TodayRequest request) {
    TodayResponse response = TodayResponse.from(today.today(request.toBirth(), request.date()));
    featureUse.record(Feature.TODAY);
    return response;
  }
}
