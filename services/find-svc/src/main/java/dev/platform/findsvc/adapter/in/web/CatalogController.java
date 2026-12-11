package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.application.DictionaryDocument;
import dev.platform.findsvc.domain.place.ProvinceCatalog;
import dev.platform.findsvc.domain.place.ProvinceMatch;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CatalogController {

  private static final int DEFAULT_LIMIT = 10;
  private static final int MAX_LIMIT = 20;

  private final ProvinceCatalog catalog;
  private final DictionaryDocument dictionary;

  public CatalogController(ProvinceCatalog catalog, DictionaryDocument dictionary) {
    this.dictionary = dictionary;
    this.catalog = catalog;
  }

  @GetMapping("/find/catalog/provinces")
  List<ProvinceHit> provinces(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit) {
    var capped = Math.max(1, Math.min(limit, MAX_LIMIT));
    return catalog.search(q, capped).stream().map(ProvinceHit::of).toList();
  }

  /** The merged dictionary; the version is the ETag, so clients revalidate cheaply. */
  @GetMapping(value = "/find/catalog/dictionary", produces = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<String> dictionary() {
    return ResponseEntity.ok()
        .eTag("\"" + dictionary.dictionary().version() + "\"")
        .cacheControl(CacheControl.noCache())
        .body(dictionary.json());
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
