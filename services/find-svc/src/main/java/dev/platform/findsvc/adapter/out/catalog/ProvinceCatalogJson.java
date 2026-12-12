package dev.platform.findsvc.adapter.out.catalog;

import dev.platform.findsvc.domain.place.OldProvince;
import dev.platform.findsvc.domain.place.Province;
import dev.platform.findsvc.domain.place.ProvinceCatalog;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Loads catalog/provinces.json (Nghị quyết 202/2025/QH15) from the classpath. */
public final class ProvinceCatalogJson {

  private static final String RESOURCE = "/catalog/provinces.json";

  private ProvinceCatalogJson() {}

  public static ProvinceCatalog load(JsonMapper json) {
    try (var in = ProvinceCatalogJson.class.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        throw new IllegalStateException("missing classpath resource " + RESOURCE);
      }
      JsonNode root = json.readTree(in);
      var provinces = new java.util.ArrayList<Province>();
      for (var n : root.get("provinces")) {
        provinces.add(
            new Province(
                n.get("code").asString(),
                n.get("name").asString(),
                strings(n.get("aliases")),
                strings(n.get("merged_from"))));
      }
      var old = new java.util.ArrayList<OldProvince>();
      for (var n : root.get("old")) {
        old.add(
            new OldProvince(
                n.get("code").asString(),
                n.get("name").asString(),
                strings(n.get("aliases")),
                n.get("new_code").asString()));
      }
      return new ProvinceCatalog(provinces, old);
    } catch (IOException e) {
      throw new UncheckedIOException("cannot read " + RESOURCE, e);
    }
  }

  private static List<String> strings(JsonNode array) {
    var out = new java.util.ArrayList<String>();
    if (array != null) {
      array.forEach(n -> out.add(n.asString()));
    }
    return out;
  }
}
