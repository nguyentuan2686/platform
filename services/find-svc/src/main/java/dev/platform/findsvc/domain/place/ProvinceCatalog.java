package dev.platform.findsvc.domain.place;

import dev.platform.findsvc.domain.text.VietnameseText;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The 34 provinces after the 2025 merger and the 63 before it, searchable without accents. */
public final class ProvinceCatalog {

  private final List<Province> provinces;
  private final List<OldProvince> oldProvinces;
  private final Map<String, Province> byCode = new HashMap<>();
  private final Map<String, OldProvince> oldByCode = new HashMap<>();

  public ProvinceCatalog(List<Province> provinces, List<OldProvince> oldProvinces) {
    this.provinces = List.copyOf(provinces);
    this.oldProvinces = List.copyOf(oldProvinces);
    this.provinces.forEach(p -> byCode.put(p.code(), p));
    this.oldProvinces.forEach(o -> oldByCode.put(o.code(), o));
  }

  public List<Province> provinces() {
    return provinces;
  }

  public List<OldProvince> oldProvinces() {
    return oldProvinces;
  }

  public Optional<Province> byCode(String code) {
    return Optional.ofNullable(byCode.get(code));
  }

  public Optional<OldProvince> oldByCode(String code) {
    return Optional.ofNullable(oldByCode.get(code));
  }

  /**
   * Matches the accent-free query against names and aliases: exact first, then prefix, then
   * contains. New provinces come before old ones at the same rank; an old province whose code is
   * also a new province is listed once, as the new one. An empty query lists the new provinces.
   */
  public List<ProvinceMatch> search(String query, int limit) {
    var q = VietnameseText.normalize(query);
    var ranked = new ArrayList<Ranked>();
    for (var p : provinces) {
      rank(q, p.name(), p.aliases())
          .ifPresent(
              r ->
                  ranked.add(
                      new Ranked(
                          r, new ProvinceMatch(p.code(), p.name(), p.code(), p.name(), false))));
    }
    for (var o : oldProvinces) {
      if (q.isEmpty() || byCode.containsKey(o.code())) {
        continue;
      }
      var home = byCode.get(o.newCode());
      rank(q, o.name(), o.aliases())
          .ifPresent(
              r ->
                  ranked.add(
                      new Ranked(
                          r,
                          new ProvinceMatch(o.code(), o.name(), home.code(), home.name(), true))));
    }
    return ranked.stream()
        .sorted(
            Comparator.<Ranked>comparingInt(r -> r.rank)
                .thenComparing(r -> r.match.old())
                .thenComparing(r -> VietnameseText.normalize(r.match.name())))
        .limit(Math.max(limit, 0))
        .map(r -> r.match)
        .toList();
  }

  private static java.util.OptionalInt rank(String q, String name, List<String> aliases) {
    if (q.isEmpty()) {
      return java.util.OptionalInt.of(0);
    }
    var best = Integer.MAX_VALUE;
    var names = new ArrayList<String>(aliases);
    names.add(name);
    for (var n : names) {
      var s = VietnameseText.normalize(n);
      if (s.equals(q)) {
        best = Math.min(best, 0);
      } else if (s.startsWith(q)) {
        best = Math.min(best, 1);
      } else if (s.contains(q)) {
        best = Math.min(best, 2);
      }
    }
    return best == Integer.MAX_VALUE
        ? java.util.OptionalInt.empty()
        : java.util.OptionalInt.of(best);
  }

  private record Ranked(int rank, ProvinceMatch match) {}
}
