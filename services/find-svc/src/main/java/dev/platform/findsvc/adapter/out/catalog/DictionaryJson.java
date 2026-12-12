package dev.platform.findsvc.adapter.out.catalog;

import dev.platform.findsvc.application.DictionaryDocument;
import dev.platform.findsvc.domain.dictionary.Dictionary;
import dev.platform.findsvc.domain.dictionary.Entry;
import dev.platform.findsvc.domain.dictionary.Species;
import dev.platform.findsvc.domain.dictionary.Topic;
import dev.platform.findsvc.domain.post.PurposeKind;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Loads dictionary/*.json from the classpath into a {@link Dictionary} and its merged JSON. */
public final class DictionaryJson {

  private static final String DIR = "/dictionary/";

  private DictionaryJson() {}

  public static DictionaryDocument load(JsonMapper json) {
    var items = read(json, "item-categories");
    var places = read(json, "place-types");
    var species = read(json, "species");
    var colors = read(json, "colors");
    var materials = read(json, "materials");
    var topics = read(json, "purpose-topics");

    var version = version(items, places, species, colors, materials, topics);

    var merged = json.createObjectNode();
    merged.put("version", version);
    merged.set("item_categories", items);
    merged.set("place_types", places);
    merged.set("species", species);
    merged.set("colors", colors);
    merged.set("materials", materials);
    merged.set("purpose_topics", topics);

    var dictionary =
        new Dictionary(
            version,
            entries(items),
            entries(places),
            speciesOf(species),
            entries(colors),
            entries(materials),
            topicsOf(topics));
    return new DictionaryDocument(dictionary, json.writeValueAsString(merged));
  }

  private static JsonNode read(JsonMapper json, String name) {
    var resource = DIR + name + ".json";
    try (var in = DictionaryJson.class.getResourceAsStream(resource)) {
      if (in == null) {
        throw new IllegalStateException("missing classpath resource " + resource);
      }
      return json.readTree(in);
    } catch (IOException e) {
      throw new UncheckedIOException("cannot read " + resource, e);
    }
  }

  /** A content hash: any edit to any file changes the version and so the ETag. */
  private static String version(JsonNode... files) {
    try {
      var sha = MessageDigest.getInstance("SHA-256");
      for (var f : files) {
        sha.update(f.toString().getBytes(StandardCharsets.UTF_8));
      }
      return HexFormat.of().formatHex(sha.digest()).substring(0, 16);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static List<Entry> entries(JsonNode array) {
    var out = new ArrayList<Entry>();
    for (var n : array) {
      out.add(
          new Entry(
              n.get("code").asString(),
              n.get("label").asString(),
              strings(n.get("synonyms")),
              n.has("group") ? n.get("group").asString() : null,
              strings(n.get("related"))));
    }
    return out;
  }

  private static List<Species> speciesOf(JsonNode array) {
    var out = new ArrayList<Species>();
    for (var n : array) {
      out.add(
          new Species(
              n.get("code").asString(),
              n.get("label").asString(),
              strings(n.get("synonyms")),
              entries(n.get("breeds"))));
    }
    return out;
  }

  private static List<Topic> topicsOf(JsonNode array) {
    var out = new ArrayList<Topic>();
    for (var n : array) {
      out.add(topic(n, PurposeKind.valueOf(n.get("kind").asString())));
    }
    return out;
  }

  private static Topic topic(JsonNode n, PurposeKind kind) {
    var subs = new ArrayList<Topic>();
    if (n.has("subtopics")) {
      for (var s : n.get("subtopics")) {
        subs.add(topic(s, kind));
      }
    }
    return new Topic(
        n.get("code").asString(),
        n.get("label").asString(),
        strings(n.get("synonyms")),
        kind,
        subs);
  }

  private static List<String> strings(JsonNode array) {
    var out = new ArrayList<String>();
    if (array != null) {
      array.forEach(n -> out.add(n.asString()));
    }
    return out;
  }
}
