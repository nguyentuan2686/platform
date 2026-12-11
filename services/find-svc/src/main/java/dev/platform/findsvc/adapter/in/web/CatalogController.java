package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.domain.place.ProvinceCatalog;
import dev.platform.findsvc.domain.place.ProvinceMatch;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CatalogController {

  private static final int DEFAULT_LIMIT = 10;
  private static final int MAX_LIMIT = 20;

  private final ProvinceCatalog catalog;

  public CatalogController(ProvinceCatalog catalog) {
    this.catalog = catalog;
  }

  @GetMapping("/find/catalog/provinces")
  List<ProvinceHit> provinces(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit) {
    var capped = Math.max(1, Math.min(limit, MAX_LIMIT));
    return catalog.search(q, capped).stream().map(ProvinceHit::of).toList();
  }

  record ProvinceHit(
      String code,
      String name,
      @JsonProperty("new_code") String newCode,
      @JsonProperty("new_name") String newName,
      boolean old) {
    static ProvinceHit of(ProvinceMatch m) {
      return new ProvinceHit(m.code(), m.name(), m.newCode(), m.newName(), m.old());
    }
  }
}
