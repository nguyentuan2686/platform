package dev.platform.findsvc.domain.dictionary;

import dev.platform.findsvc.domain.post.PurposeKind;
import dev.platform.findsvc.domain.text.VietnameseText;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The keyword dictionary: Vietnamese synonyms folded to stable dotted codes. Immutable. */
public final class Dictionary {

  private final String version;
  private final List<Entry> itemCategories;
  private final List<Entry> placeTypes;
  private final List<Species> species;
  private final List<Entry> colors;
  private final List<Entry> materials;
  private final List<Topic> topics;

  private final Map<String, Entry> itemsByCode = new HashMap<>();
  private final Map<String, Species> speciesByCode = new HashMap<>();
  private final Map<String, PurposeKind> kindByTopic = new HashMap<>();
  private final Map<String, String> codeByPhrase = new HashMap<>();
  private int maxPhraseTokens = 1;

  public Dictionary(
      String version,
      List<Entry> itemCategories,
      List<Entry> placeTypes,
      List<Species> species,
      List<Entry> colors,
      List<Entry> materials,
      List<Topic> topics) {
    this.version = version;
    this.itemCategories = List.copyOf(itemCategories);
    this.placeTypes = List.copyOf(placeTypes);
    this.species = List.copyOf(species);
    this.colors = List.copyOf(colors);
    this.materials = List.copyOf(materials);
    this.topics = List.copyOf(topics);
    index();
  }

  // Registration order is the tie-break for a phrase that two files share ("cho" is both a dog
  // and a market): items first, then places, species, colors, materials, topics.
  private void index() {
    for (var e : itemCategories) {
      itemsByCode.put(e.code(), e);
      register(e.code(), e.label(), e.synonyms());
    }
    for (var e : placeTypes) {
      register(e.code(), e.label(), e.synonyms());
    }
    for (var s : species) {
      speciesByCode.put(s.code(), s);
      register(s.code(), s.label(), s.synonyms());
      for (var b : s.breeds()) {
        register(b.code(), b.label(), b.synonyms());
      }
    }
    for (var e : colors) {
      register(e.code(), e.label(), e.synonyms());
    }
    for (var e : materials) {
      register(e.code(), e.label(), e.synonyms());
    }
    for (var t : topics) {
      indexTopic(t, t.kind());
    }
  }

  private void indexTopic(Topic t, PurposeKind kind) {
    kindByTopic.put(t.code(), kind);
    register(t.code(), t.label(), t.synonyms());
    for (var sub : t.subtopics()) {
      indexTopic(sub, kind);
    }
  }

  private void register(String code, String label, List<String> synonyms) {
    var phrases = new LinkedHashSet<String>();
    phrases.add(label);
    phrases.addAll(synonyms);
    for (var p : phrases) {
      var tokens = VietnameseText.tokens(p);
      if (!tokens.isEmpty()) {
        codeByPhrase.putIfAbsent(String.join(" ", tokens), code);
        maxPhraseTokens = Math.max(maxPhraseTokens, tokens.size());
      }
    }
  }

  public String version() {
    return version;
  }

  public List<Entry> itemCategories() {
    return itemCategories;
  }

  public List<Entry> placeTypes() {
    return placeTypes;
  }

  public List<Species> species() {
    return species;
  }

  public List<Entry> colors() {
    return colors;
  }

  public List<Entry> materials() {
    return materials;
  }

  public List<Topic> topics() {
    return topics;
  }

  public Optional<Entry> itemCategory(String code) {
    return Optional.ofNullable(itemsByCode.get(code));
  }

  public boolean isDocument(String itemCode) {
    return itemCategory(itemCode).map(e -> "DOCUMENT".equals(e.group())).orElse(false);
  }

  public boolean isSpecies(String code) {
    return speciesByCode.containsKey(code);
  }

  public boolean isTopic(String code) {
    return kindByTopic.containsKey(code);
  }

  /** Throws IllegalArgumentException for a code that is not a topic; check {@link #isTopic}. */
  public PurposeKind kindOf(String topicCode) {
    var kind = kindByTopic.get(topicCode);
    if (kind == null) {
      throw new IllegalArgumentException("unknown purpose topic: " + topicCode);
    }
    return kind;
  }

  public Set<String> breedsOf(String speciesCode) {
    var s = speciesByCode.get(speciesCode);
    var out = new LinkedHashSet<String>();
    if (s != null) {
      s.breeds().forEach(b -> out.add(b.code()));
    }
    return out;
  }

  /**
   * The code of the longest synonym phrase found in the text (windows of up to the longest known
   * synonym, leftmost first), so "can cuoc cong dan" beats "can cuoc". Accents and case do not
   * matter.
   */
  public Optional<String> canonical(String phrase) {
    var tokens = VietnameseText.tokens(phrase);
    for (int len = Math.min(maxPhraseTokens, tokens.size()); len >= 1; len--) {
      for (int from = 0; from + len <= tokens.size(); from++) {
        var hit = codeByPhrase.get(String.join(" ", tokens.subList(from, from + len)));
        if (hit != null) {
          return Optional.of(hit);
        }
      }
    }
    return Optional.empty();
  }
}
