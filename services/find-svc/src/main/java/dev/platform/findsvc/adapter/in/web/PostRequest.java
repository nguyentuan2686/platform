package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.adapter.json.AttributesJson;
import dev.platform.findsvc.domain.post.DocSecret;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostDraft;
import dev.platform.findsvc.domain.post.Side;
import java.time.LocalDate;
import tools.jackson.databind.JsonNode;

/**
 * Body of create and replace. {@code doc_number} and {@code doc_holder_name} are write-only: they
 * go to the hasher and are never echoed; {@link #toString()} hides them because Spring logs the
 * bound body at DEBUG.
 */
public record PostRequest(
    PostDomain domain,
    Side side,
    String title,
    String description,
    LocationJson location,
    @JsonProperty("event_date") LocalDate eventDate,
    @JsonProperty("date_from") LocalDate dateFrom,
    @JsonProperty("date_to") LocalDate dateTo,
    JsonNode attributes,
    @JsonProperty("doc_number") String docNumber,
    @JsonProperty("doc_holder_name") String docHolderName) {

  PostDraft toDraft() {
    var doc =
        docNumber == null && docHolderName == null ? null : new DocSecret(docNumber, docHolderName);
    return new PostDraft(
        domain,
        side,
        title,
        description,
        location == null ? null : location.toDomain(),
        eventDate,
        dateFrom,
        dateTo,
        AttributesJson.fromRequest(domain, attributes),
        doc);
  }

  @Override
  public String toString() {
    return "PostRequest[domain=" + domain + ", side=" + side + "]";
  }
}
