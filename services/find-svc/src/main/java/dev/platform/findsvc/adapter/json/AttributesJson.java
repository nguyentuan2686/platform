package dev.platform.findsvc.adapter.json;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.platform.findsvc.domain.post.Attributes;
import dev.platform.findsvc.domain.post.LostItemAttrs;
import dev.platform.findsvc.domain.post.PetAttrs;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostRejected;
import dev.platform.findsvc.domain.post.PurposeAttrs;
import dev.platform.findsvc.domain.post.RoommateAttrs;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/**
 * The snake_case JSON form of {@link Attributes}, shared by the API and the {@code attrs} jsonb
 * column so both speak the same keys. Nulls are left out.
 */
public final class AttributesJson {

  private static final JsonMapper MAPPER =
      JsonMapper.builder()
          .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
          .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .changeDefaultPropertyInclusion(
              incl -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
          .build();

  /**
   * Stored attrs are read leniently: a key written by a newer version (additive evolution) is
   * ignored, never a failed read.
   */
  private static final ObjectReader STORED =
      MAPPER.reader().without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

  private AttributesJson() {}

  public static Class<? extends Attributes> typeOf(PostDomain domain) {
    return switch (domain) {
      case LOST_ITEM -> LostItemAttrs.class;
      case PET -> PetAttrs.class;
      case PURPOSE -> PurposeAttrs.class;
      case ROOMMATE -> RoommateAttrs.class;
    };
  }

  /**
   * Request attributes for a domain; null when absent. A shape that does not bind (unknown key,
   * wrong type) is a {@link PostRejected} on {@code attributes}, without the submitted values.
   */
  public static Attributes fromRequest(PostDomain domain, JsonNode node) {
    if (domain == null || node == null || node.isNull() || node.isMissingNode()) {
      return null;
    }
    if (!node.isObject()) {
      throw new PostRejected("attributes", "invalid");
    }
    try {
      return MAPPER.treeToValue(node, typeOf(domain));
    } catch (JacksonException e) {
      throw new PostRejected("attributes", "invalid");
    }
  }

  public static JsonNode toTree(Attributes attributes) {
    return MAPPER.valueToTree(attributes);
  }

  public static String write(Attributes attributes) {
    return MAPPER.writeValueAsString(attributes);
  }

  /** Attributes from the {@code attrs} column; unknown keys are ignored. */
  public static Attributes read(PostDomain domain, String json) {
    return STORED.forType(typeOf(domain)).readValue(json);
  }
}
