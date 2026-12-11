package dev.platform.findsvc.adapter.out.persistence;

import dev.platform.findsvc.adapter.json.AttributesJson;
import dev.platform.findsvc.application.PostQuery;
import dev.platform.findsvc.application.port.PostRepository;
import dev.platform.findsvc.domain.post.Location;
import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostDocHash;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.Side;
import dev.platform.findsvc.domain.text.VietnameseText;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public class JdbcPostRepository implements PostRepository {

  private static final String COLUMNS =
      "id, owner_account_id, domain, side, title, description, province_new, province_old, ward,"
          + " landmarks, lat, lng, event_date, date_from, date_to, status, expires_at,"
          + " boosted_until, attrs::text AS attrs, created_at, updated_at";

  /** The sort key; a missing boost sorts as the epoch, i.e. after every real boost. */
  private static final String BOOST = "coalesce(boosted_until, TIMESTAMPTZ 'epoch')";

  private final JdbcTemplate jdbc;
  private final TransactionTemplate tx;

  public JdbcPostRepository(JdbcTemplate jdbc, TransactionTemplate tx) {
    this.jdbc = jdbc;
    this.tx = tx;
  }

  @Override
  public Optional<Post> findById(UUID id) {
    return jdbc.query("SELECT " + COLUMNS + " FROM post WHERE id = ?", this::row, id).stream()
        .findFirst();
  }

  @Override
  public void save(Post post) {
    var loc = post.location();
    jdbc.update(
        "INSERT INTO post (id, owner_account_id, domain, side, title, description, province_new,"
            + " province_old, ward, ward_norm, landmarks, landmarks_norm, lat, lng, event_date,"
            + " date_from, date_to, status, expires_at, boosted_until, attrs, created_at,"
            + " updated_at)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)"
            + " ON CONFLICT (id) DO UPDATE SET side = EXCLUDED.side, title = EXCLUDED.title,"
            + " description = EXCLUDED.description, province_new = EXCLUDED.province_new,"
            + " province_old = EXCLUDED.province_old, ward = EXCLUDED.ward,"
            + " ward_norm = EXCLUDED.ward_norm, landmarks = EXCLUDED.landmarks,"
            + " landmarks_norm = EXCLUDED.landmarks_norm, lat = EXCLUDED.lat, lng = EXCLUDED.lng,"
            + " event_date = EXCLUDED.event_date, date_from = EXCLUDED.date_from,"
            + " date_to = EXCLUDED.date_to, status = EXCLUDED.status,"
            + " expires_at = EXCLUDED.expires_at, boosted_until = EXCLUDED.boosted_until,"
            + " attrs = EXCLUDED.attrs, updated_at = EXCLUDED.updated_at",
        post.id(),
        post.ownerAccountId(),
        post.domain().name(),
        post.side().name(),
        post.title(),
        post.description(),
        loc.provinceNew(),
        loc.provinceOld(),
        loc.ward(),
        loc.ward() == null ? null : VietnameseText.normalize(loc.ward()),
        loc.landmarks().toArray(String[]::new),
        loc.landmarks().stream().map(VietnameseText::normalize).toArray(String[]::new),
        loc.lat(),
        loc.lng(),
        post.eventDate(),
        post.dateFrom(),
        post.dateTo(),
        post.status().name(),
        ts(post.expiresAt()),
        ts(post.boostedUntil()),
        AttributesJson.write(post.attributes()),
        ts(post.createdAt()),
        ts(post.updatedAt()));
  }

  @Override
  public void saveWithDocHash(Post post, PostDocHash hash) {
    tx.executeWithoutResult(
        status -> {
          save(post);
          jdbc.update(
              "INSERT INTO post_doc_hash (post_id, category, number_hash, name_hash)"
                  + " VALUES (?, ?, ?, ?) ON CONFLICT (post_id) DO UPDATE SET"
                  + " category = EXCLUDED.category, number_hash = EXCLUDED.number_hash,"
                  + " name_hash = EXCLUDED.name_hash",
              post.id(),
              hash.category(),
              hash.hashes().number(),
              hash.hashes().holderName());
        });
  }

  @Override
  public void saveDroppingDocHash(Post post) {
    tx.executeWithoutResult(
        status -> {
          save(post);
          jdbc.update("DELETE FROM post_doc_hash WHERE post_id = ?", post.id());
        });
  }

  @Override
  public void delete(UUID id) {
    jdbc.update("DELETE FROM post WHERE id = ?", id);
  }

  @Override
  public List<Post> list(PostQuery q) {
    var sql = new StringBuilder("SELECT ").append(COLUMNS);
    sql.append(" FROM post WHERE status = 'OPEN' AND expires_at > ?");
    var args = new ArrayList<Object>();
    args.add(ts(q.now()));
    if (q.domain() != null) {
      sql.append(" AND domain = ?");
      args.add(q.domain().name());
    }
    if (q.side() != null) {
      sql.append(" AND side = ?");
      args.add(q.side().name());
    }
    if (q.provinceNew() != null) {
      sql.append(" AND province_new = ?");
      args.add(q.provinceNew());
    }
    if (q.after() != null) {
      var boost = ts(q.after().boostedUntil() == null ? Instant.EPOCH : q.after().boostedUntil());
      var created = ts(q.after().createdAt());
      sql.append(" AND (")
          .append(BOOST)
          .append(" < ? OR (")
          .append(BOOST)
          .append(" = ? AND (created_at < ? OR (created_at = ? AND id > ?))))");
      args.addAll(List.of(boost, boost, created, created, q.after().id()));
    }
    sql.append(" ORDER BY ").append(BOOST).append(" DESC, created_at DESC, id LIMIT ?");
    args.add(q.limit());
    return jdbc.query(sql.toString(), this::row, args.toArray());
  }

  @Override
  public List<Post> findByOwner(UUID owner) {
    return jdbc.query(
        "SELECT " + COLUMNS + " FROM post WHERE owner_account_id = ? ORDER BY created_at DESC, id",
        this::row,
        owner);
  }

  @Override
  public long countCreatedSince(UUID owner, Instant since) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM post WHERE owner_account_id = ? AND created_at >= ?",
            Long.class,
            owner,
            ts(since));
    return count == null ? 0 : count;
  }

  private Post row(ResultSet rs, int rowNum) throws SQLException {
    var domain = PostDomain.valueOf(rs.getString("domain"));
    return new Post(
        rs.getObject("id", UUID.class),
        rs.getObject("owner_account_id", UUID.class),
        domain,
        Side.valueOf(rs.getString("side")),
        rs.getString("title"),
        rs.getString("description"),
        new Location(
            rs.getString("province_new"),
            rs.getString("province_old"),
            rs.getString("ward"),
            strings(rs.getArray("landmarks")),
            rs.getObject("lat", Double.class),
            rs.getObject("lng", Double.class)),
        rs.getObject("event_date", LocalDate.class),
        rs.getObject("date_from", LocalDate.class),
        rs.getObject("date_to", LocalDate.class),
        PostStatus.valueOf(rs.getString("status")),
        instant(rs, "expires_at"),
        instant(rs, "boosted_until"),
        AttributesJson.read(domain, rs.getString("attrs")),
        instant(rs, "created_at"),
        instant(rs, "updated_at"));
  }

  private static List<String> strings(Array array) throws SQLException {
    return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    var value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  private static OffsetDateTime ts(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
