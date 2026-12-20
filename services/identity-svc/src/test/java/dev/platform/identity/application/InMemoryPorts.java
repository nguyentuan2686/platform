package dev.platform.identity.application;

import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.ShareId;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.SiteMail;
import dev.platform.identity.domain.Subject;
import dev.platform.identity.domain.ThrottleScope;
import dev.platform.identity.domain.ThrottleState;
import dev.platform.identity.domain.Username;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** In-memory fakes of every application port, shared by the application tests. */
final class InMemoryPorts {

  private InMemoryPorts() {}

  /** Mail settings for the application tests: tử vi at {@code tuviBase}, astro at astro.test. */
  static SiteMailSettings siteMail(String tuviBase) {
    return new SiteMailSettings(
        new SiteMail("no-reply@localhost", URI.create(tuviBase), null),
        new SiteMail("no-reply@astro.test", URI.create("https://astro.test"), "Star Keeper"));
  }

  static final class Accounts implements AccountRepositoryPort {
    /** Tử vi emails (astro ones are in {@link #astroByEmail}). */
    final Map<String, UUID> byEmail = new HashMap<>();

    final Map<String, UUID> astroByEmail = new HashMap<>();
    final Set<UUID> all = new HashSet<>();
    final Map<UUID, Site> sites = new HashMap<>();
    final Map<UUID, String> displayNames = new HashMap<>();

    /** Tử vi identities (astro ones are in {@link #astroIdentities}). */
    final Map<LoginProvider, Map<String, UUID>> identities = new EnumMap<>(LoginProvider.class);

    final Map<LoginProvider, Map<String, UUID>> astroIdentities =
        new EnumMap<>(LoginProvider.class);
    final Map<String, UUID> byGoogleSub = subjects(LoginProvider.GOOGLE);
    UUID conflictOnNextLink;
    boolean alwaysConflict;

    Map<String, UUID> subjects(LoginProvider provider) {
      return subjects(Site.TUVI, provider);
    }

    Map<String, UUID> subjects(Site site, LoginProvider provider) {
      return (site == Site.TUVI ? identities : astroIdentities)
          .computeIfAbsent(provider, p -> new HashMap<>());
    }

    Map<String, UUID> emails(Site site) {
      return site == Site.TUVI ? byEmail : astroByEmail;
    }

    private Site site(UUID accountId) {
      return sites.getOrDefault(accountId, Site.TUVI);
    }

    @Override
    public Upserted upsert(Site site, Email email, Instant now) {
      UUID existing = emails(site).get(email.value());
      if (existing != null) {
        return new Upserted(existing, false);
      }
      UUID id = UUID.randomUUID();
      emails(site).put(email.value(), id);
      all.add(id);
      sites.put(id, site);
      return new Upserted(id, true);
    }

    @Override
    public UUID create(Site site, Email email, String displayName, Instant now) {
      UUID id = UUID.randomUUID();
      all.add(id);
      sites.put(id, site);
      if (email != null && !emails(site).containsKey(email.value())) {
        emails(site).put(email.value(), id);
      }
      if (displayName != null) {
        displayNames.put(id, displayName);
      }
      return id;
    }

    @Override
    public Optional<Site> siteOf(UUID accountId) {
      return all.contains(accountId) ? Optional.of(site(accountId)) : Optional.empty();
    }

    @Override
    public Optional<Email> findEmail(UUID accountId) {
      return emails(site(accountId)).entrySet().stream()
          .filter(e -> e.getValue().equals(accountId))
          .findFirst()
          .map(e -> new Email(e.getKey()));
    }

    @Override
    public Optional<String> findDisplayName(UUID accountId) {
      return Optional.ofNullable(displayNames.get(accountId));
    }

    @Override
    public void setDisplayName(UUID accountId, String displayName) {
      if (displayName == null) {
        displayNames.remove(accountId);
      } else {
        displayNames.put(accountId, displayName);
      }
    }

    @Override
    public void setDisplayNameIfAbsent(UUID accountId, String displayName) {
      displayNames.putIfAbsent(accountId, displayName);
    }

    @Override
    public Optional<UUID> findByEmail(Site site, Email email) {
      return Optional.ofNullable(emails(site).get(email.value()));
    }

    @Override
    public boolean setEmail(UUID accountId, Email email) {
      Map<String, UUID> emails = emails(site(accountId));
      UUID holder = emails.get(email.value());
      if (holder != null && !holder.equals(accountId)) {
        return false;
      }
      emails.values().removeIf(accountId::equals);
      emails.put(email.value(), accountId);
      return true;
    }

    @Override
    public Optional<UUID> findByIdentity(Site site, LoginProvider provider, String subject) {
      return Optional.ofNullable(subjects(site, provider).get(subject));
    }

    /** Test helper kept from before account_identity. */
    boolean linkGoogleSub(UUID accountId, String sub) {
      return linkIdentity(accountId, LoginProvider.GOOGLE, sub, Instant.EPOCH);
    }

    @Override
    public boolean linkIdentity(
        UUID accountId, LoginProvider provider, String subject, Instant now) {
      if (alwaysConflict) {
        throw new AccountConflictException();
      }
      Map<String, UUID> subjects = subjects(site(accountId), provider);
      if (conflictOnNextLink != null) {
        subjects.put(subject, conflictOnNextLink);
        conflictOnNextLink = null;
        throw new AccountConflictException();
      }
      if (subjects.containsValue(accountId) || subjects.containsKey(subject)) {
        return false;
      }
      subjects.put(subject, accountId);
      return true;
    }

    @Override
    public boolean unlinkIdentity(UUID accountId, LoginProvider provider) {
      return subjects(site(accountId), provider).values().removeIf(accountId::equals);
    }

    @Override
    public List<LinkedIdentity> identities(UUID accountId) {
      List<LinkedIdentity> out = new ArrayList<>();
      (site(accountId) == Site.TUVI ? identities : astroIdentities)
          .forEach(
              (provider, subjects) -> {
                if (subjects.containsValue(accountId)) {
                  out.add(new LinkedIdentity(provider, Instant.EPOCH));
                }
              });
      return out;
    }
  }

  static final class Credentials implements CredentialRepositoryPort {
    final Map<UUID, StoredCredential> byAccount = new HashMap<>();

    @Override
    public Optional<StoredCredential> findByUsername(Site site, Username username) {
      return byAccount.values().stream()
          .filter(c -> c.site() == site && c.username().equals(username))
          .findFirst();
    }

    @Override
    public Optional<StoredCredential> findByAccount(UUID accountId) {
      return Optional.ofNullable(byAccount.get(accountId));
    }

    @Override
    public boolean insert(
        Site site,
        UUID accountId,
        Username username,
        String passwordHash,
        byte[] recoverySha256,
        Instant now) {
      if (byAccount.containsKey(accountId) || findByUsername(site, username).isPresent()) {
        return false;
      }
      byAccount.put(
          accountId,
          new StoredCredential(accountId, site, username, passwordHash, recoverySha256, null));
      return true;
    }

    @Override
    public void updatePassword(UUID accountId, String passwordHash, Instant now) {
      StoredCredential c = byAccount.get(accountId);
      byAccount.put(
          accountId,
          new StoredCredential(
              accountId,
              c.site(),
              c.username(),
              passwordHash,
              c.recoverySha256(),
              c.pendingEmail()));
    }

    @Override
    public void updateRecoveryCode(UUID accountId, byte[] recoverySha256, Instant now) {
      StoredCredential c = byAccount.get(accountId);
      byAccount.put(
          accountId,
          new StoredCredential(
              accountId,
              c.site(),
              c.username(),
              c.passwordHash(),
              recoverySha256,
              c.pendingEmail()));
    }

    @Override
    public void setPendingEmail(UUID accountId, Email email, Instant now) {
      StoredCredential c = byAccount.get(accountId);
      if (c == null) {
        return;
      }
      byAccount.put(
          accountId,
          new StoredCredential(
              accountId, c.site(), c.username(), c.passwordHash(), c.recoverySha256(), email));
    }
  }

  static final class Tokens implements AccountTokenRepositoryPort {
    final List<PendingToken> saved = new ArrayList<>();
    final Set<PendingToken> used = new HashSet<>();

    @Override
    public void lock(UUID accountId) {}

    @Override
    public void save(PendingToken token) {
      saved.add(token);
    }

    @Override
    public List<Instant> requestTimesSince(UUID accountId, Instant since) {
      return saved.stream()
          .filter(t -> t.accountId().equals(accountId) && t.createdAt().isAfter(since))
          .map(PendingToken::createdAt)
          .toList();
    }

    @Override
    public long countForClientSince(ClientKey client, Instant since) {
      return saved.stream()
          .filter(t -> client.equals(t.client()) && t.createdAt().isAfter(since))
          .count();
    }

    @Override
    public long countSince(Instant since) {
      return saved.stream().filter(t -> t.createdAt().isAfter(since)).count();
    }

    private Optional<PendingToken> active(byte[] sha, Purpose purpose, Instant now) {
      return saved.stream()
          .filter(t -> Arrays.equals(t.tokenSha256(), sha) && t.purpose() == purpose)
          .filter(t -> !used.contains(t) && t.expiresAt().isAfter(now))
          .findFirst();
    }

    @Override
    public Optional<Redeemable> find(byte[] tokenSha256, Purpose purpose, Instant now) {
      return active(tokenSha256, purpose, now).map(t -> new Redeemable(t.accountId(), t.email()));
    }

    @Override
    public boolean consume(byte[] tokenSha256, Purpose purpose, Instant now) {
      Optional<PendingToken> token = active(tokenSha256, purpose, now);
      token.ifPresent(used::add);
      return token.isPresent();
    }
  }

  static final class Throttles implements ThrottleRepositoryPort {
    final Map<String, ThrottleState> rows = new HashMap<>();

    private static String id(ThrottleScope scope, ClientKey key) {
      return scope.id() + "/" + key.value();
    }

    @Override
    public ThrottleState read(ThrottleScope scope, ClientKey key) {
      return rows.getOrDefault(id(scope, key), ThrottleState.NONE);
    }

    @Override
    public ThrottleState update(
        ThrottleScope scope, ClientKey key, UnaryOperator<ThrottleState> change) {
      ThrottleState next = change.apply(read(scope, key));
      rows.put(id(scope, key), next);
      return next;
    }

    @Override
    public void clear(ThrottleScope scope, ClientKey key) {
      rows.remove(id(scope, key));
    }

    long count(ThrottleScope scope) {
      return rows.keySet().stream().filter(k -> k.startsWith(scope.id() + "/")).count();
    }
  }

  /** A fast stand-in for Argon2: "h:" + password; records how often it ran. */
  static final class Hasher implements PasswordHasherPort {
    int hashes;
    int verifies;
    int burns;

    @Override
    public String hash(String password) {
      hashes++;
      return "h:" + password;
    }

    @Override
    public boolean matches(String password, String hash) {
      verifies++;
      return ("h:" + password).equals(hash);
    }

    @Override
    public void burn(String password) {
      burns++;
    }
  }

  static final class HumanCheck implements HumanCheckPort {
    final List<String> tokens = new ArrayList<>();
    boolean reject;

    @Override
    public boolean enabled() {
      return true;
    }

    @Override
    public void verify(String token, Optional<String> clientIp) {
      tokens.add(token);
      if (reject) {
        throw new HumanCheckFailedException();
      }
    }
  }

  /** Keys "user:x" / "ip:v4:1.2.3.4" deterministically (sha-256 hex), like the HMAC keyer. */
  static final class Keyer implements ClientKeyerPort {
    @Override
    public ClientKey key(String normalizedAddress) {
      return new ClientKey(
          java.util.HexFormat.of()
              .formatHex(dev.platform.identity.domain.SessionToken.sha256(normalizedAddress)));
    }
  }

  static final class OidcLogins implements OidcLoginRepositoryPort {
    final Map<String, PendingOidcLogin> saved = new HashMap<>();
    final Set<String> used = new HashSet<>();

    @Override
    public void save(PendingOidcLogin login) {
      saved.put(login.state(), login);
    }

    @Override
    public Optional<PendingOidcLogin> consume(LoginProvider provider, String state, Instant now) {
      PendingOidcLogin login = saved.get(state);
      if (login == null
          || login.provider() != provider
          || used.contains(state)
          || !login.expiresAt().isAfter(now)) {
        return Optional.empty();
      }
      used.add(state);
      return Optional.of(login);
    }
  }

  static final class FakeOidc implements OidcPort {
    IdTokenClaims claims;
    RuntimeException failure;
    final List<String> exchangedCodes = new ArrayList<>();
    final List<String> exchangedVerifiers = new ArrayList<>();
    final List<URI> exchangedRedirects = new ArrayList<>();
    String lastState;
    String lastNonce;
    String lastChallenge;
    URI lastRedirect;
    boolean enabled = true;
    LoginProvider provider = LoginProvider.GOOGLE;

    @Override
    public LoginProvider provider() {
      return provider;
    }

    @Override
    public boolean matchesAccountsByEmail() {
      return provider == LoginProvider.GOOGLE;
    }

    @Override
    public boolean enabled() {
      return enabled;
    }

    @Override
    public URI authorizationUri(String state, String nonce, String codeChallenge, URI redirectUri) {
      lastState = state;
      lastNonce = nonce;
      lastChallenge = codeChallenge;
      lastRedirect = redirectUri;
      return URI.create("https://idp.example/authorize?state=" + state);
    }

    @Override
    public IdTokenClaims exchange(String code, String codeVerifier, URI redirectUri) {
      exchangedCodes.add(code);
      exchangedVerifiers.add(codeVerifier);
      exchangedRedirects.add(redirectUri);
      if (failure != null) {
        throw failure;
      }
      return claims;
    }
  }

  static final class Sessions implements SessionRepositoryPort {
    final Set<UUID> guests = new HashSet<>();
    final List<StoredSession> stored = new ArrayList<>();
    final Map<UUID, Instant> revoked = new HashMap<>();
    final Map<UUID, UUID> mergedInto = new HashMap<>();
    final Map<UUID, Site> guestSites = new HashMap<>();

    @Override
    public void markGuestMerged(UUID guestId, UUID accountId) {
      mergedInto.putIfAbsent(guestId, accountId);
    }

    @Override
    public void createGuest(UUID id, Site site, Instant now) {
      guests.add(id);
      guestSites.put(id, site);
    }

    @Override
    public void save(StoredSession session) {
      stored.add(session);
    }

    @Override
    public Optional<Subject> findActive(byte[] tokenSha256, Site site, Instant now) {
      return stored.stream()
          .filter(s -> Arrays.equals(s.tokenSha256(), tokenSha256))
          .filter(s -> s.site() == site)
          .filter(s -> !revoked.containsKey(s.id()) && s.expiresAt().isAfter(now))
          .findFirst()
          .map(StoredSession::subject);
    }

    @Override
    public void revoke(byte[] tokenSha256, Instant now) {
      stored.stream()
          .filter(s -> Arrays.equals(s.tokenSha256(), tokenSha256))
          .forEach(s -> revoked.putIfAbsent(s.id(), now));
    }

    @Override
    public void revokeGuestSessions(UUID guestId, Instant now) {
      stored.stream()
          .filter(s -> s.subject() instanceof Subject.Guest g && g.id().equals(guestId))
          .forEach(s -> revoked.putIfAbsent(s.id(), now));
    }

    @Override
    public void revokeAccountSessions(UUID accountId, byte[] keepSha256, Instant now) {
      stored.stream()
          .filter(s -> s.subject() instanceof Subject.Account a && a.id().equals(accountId))
          .filter(s -> keepSha256 == null || !Arrays.equals(s.tokenSha256(), keepSha256))
          .forEach(s -> revoked.putIfAbsent(s.id(), now));
    }
  }

  static final class MagicLinks implements MagicLinkRepositoryPort {
    final List<PendingMagicLink> saved = new ArrayList<>();
    final Set<UUID> used = new HashSet<>();

    @Override
    public void lock(Site site, Email email) {}

    @Override
    public void save(PendingMagicLink link) {
      saved.add(link);
    }

    @Override
    public List<Instant> requestTimesSince(Site site, Email email, Instant since) {
      return saved.stream()
          .filter(l -> l.site() == site && l.email().equals(email))
          .filter(l -> l.createdAt().isAfter(since))
          .map(PendingMagicLink::createdAt)
          .toList();
    }

    @Override
    public long countForClientSince(ClientKey client, Instant since) {
      return saved.stream()
          .filter(l -> client.equals(l.client()) && l.createdAt().isAfter(since))
          .count();
    }

    @Override
    public long countSince(Instant since) {
      return saved.stream().filter(l -> l.createdAt().isAfter(since)).count();
    }

    @Override
    public Optional<ConsumedMagicLink> consume(byte[] tokenSha256, Site site, Instant now) {
      return saved.stream()
          .filter(l -> Arrays.equals(l.tokenSha256(), tokenSha256) && l.site() == site)
          .filter(l -> !used.contains(l.id()) && l.expiresAt().isAfter(now))
          .findFirst()
          .map(
              l -> {
                used.add(l.id());
                return new ConsumedMagicLink(l.email(), l.guestId());
              });
    }
  }

  static final class Mailer implements MailerPort {
    record Sent(Site site, Email to, URI link, String lang) {}

    final List<Sent> sent = new ArrayList<>();
    final List<Sent> verifications = new ArrayList<>();
    final List<Sent> resets = new ArrayList<>();
    boolean fail;

    @Override
    public void sendEmailVerification(Site site, Email to, URI link, String lang) {
      if (fail) {
        throw new MailDeliveryException();
      }
      verifications.add(new Sent(site, to, link, lang));
    }

    @Override
    public void sendPasswordReset(Site site, Email to, URI link, String lang) {
      if (fail) {
        throw new MailDeliveryException();
      }
      resets.add(new Sent(site, to, link, lang));
    }

    static String tokenOf(Sent mail) {
      return mail.link().getRawQuery().substring("token=".length());
    }

    @Override
    public void sendMagicLink(Site site, Email to, URI link, String lang) {
      sent.add(new Sent(site, to, link, lang));
    }

    /** The raw token from the most recent mail's link. */
    String lastToken() {
      String query = sent.get(sent.size() - 1).link().getRawQuery();
      return query.substring("token=".length());
    }
  }

  static final class Merges implements AccountMergePort {
    final List<UUID[]> merged = new ArrayList<>();

    @Override
    public void mergeGuest(UUID guestId, UUID accountId) {
      merged.add(new UUID[] {guestId, accountId});
    }
  }

  static final class Profiles implements ProfileRepositoryPort {
    final Map<UUID, StoredProfile> byId = new HashMap<>();
    final Map<UUID, Subject> owners = new HashMap<>();
    final Set<UUID> lockedAccounts = new HashSet<>();
    final List<UUID> lockCalls = new ArrayList<>();

    private Optional<UUID> idOf(Subject owner) {
      return owners.entrySet().stream()
          .filter(e -> e.getValue().equals(owner))
          .map(Map.Entry::getKey)
          .findFirst();
    }

    @Override
    public Optional<StoredProfile> find(Subject owner) {
      return idOf(owner).map(byId::get);
    }

    @Override
    public boolean insert(Subject owner, StoredProfile profile, Instant now) {
      if (idOf(owner).isPresent()) {
        return false;
      }
      byId.put(profile.id(), profile);
      owners.put(profile.id(), owner);
      return true;
    }

    @Override
    public void update(StoredProfile profile, Instant now) {
      byId.put(profile.id(), profile);
    }

    @Override
    public boolean delete(Subject owner) {
      Optional<UUID> id = idOf(owner);
      id.ifPresent(
          i -> {
            byId.remove(i);
            owners.remove(i);
          });
      return id.isPresent();
    }

    @Override
    public boolean birthLocked(UUID accountId) {
      return lockedAccounts.contains(accountId);
    }

    @Override
    public void lockAccount(UUID accountId) {
      lockCalls.add(accountId);
    }

    @Override
    public boolean moveGuestProfile(UUID guestId, UUID accountId) {
      Optional<UUID> id = idOf(new Subject.Guest(guestId));
      id.ifPresent(i -> owners.put(i, new Subject.Account(accountId)));
      return id.isPresent();
    }
  }

  static final class Shares implements ShareRepositoryPort {
    record Row(ShareId id, UUID profileId, Instant createdAt, boolean revoked) {}

    final List<Row> rows = new ArrayList<>();
    private final Profiles profiles;

    Shares(Profiles profiles) {
      this.profiles = profiles;
    }

    private Optional<Row> active(UUID profileId) {
      return rows.stream().filter(r -> r.profileId().equals(profileId) && !r.revoked()).findFirst();
    }

    @Override
    public Optional<ShareLink> findActive(Subject owner) {
      return profiles
          .find(owner)
          .flatMap(p -> active(p.id()))
          .map(r -> new ShareLink(r.id(), r.createdAt()));
    }

    @Override
    public boolean insertActive(ShareId id, Subject owner, Instant now) {
      Optional<StoredProfile> profile = profiles.find(owner);
      if (profile.isEmpty() || active(profile.get().id()).isPresent()) {
        return false;
      }
      rows.add(new Row(id, profile.get().id(), now, false));
      return true;
    }

    @Override
    public void revokeActive(Subject owner, Instant now) {
      profiles
          .find(owner)
          .flatMap(p -> active(p.id()))
          .ifPresent(
              r -> {
                rows.remove(r);
                rows.add(new Row(r.id(), r.profileId(), r.createdAt(), true));
              });
    }

    @Override
    public Optional<StoredProfile> findProfileByActiveShare(ShareId id) {
      return rows.stream()
          .filter(r -> r.id().equals(id) && !r.revoked())
          .findFirst()
          .map(r -> profiles.byId.get(r.profileId()));
    }
  }

  static final class Grants implements EntitlementGrantPort {
    final List<UUID> bonuses = new ArrayList<>();

    @Override
    public void signupBonus(UUID accountId) {
      bonuses.add(accountId);
    }
  }

  static final class AdminUses implements AdminUsePort {
    record Row(UUID accountId, UUID readingId, String topic, Instant at, Instant refundedAt) {}

    final Map<UUID, Row> rows = new HashMap<>();

    @Override
    public Optional<Use> find(UUID readingId) {
      return Optional.ofNullable(rows.get(readingId))
          .map(r -> new Use(r.accountId(), r.readingId(), r.refundedAt()));
    }

    @Override
    public int countSince(UUID accountId, Instant since) {
      return (int)
          rows.values().stream()
              .filter(r -> r.accountId().equals(accountId) && !r.at().isBefore(since))
              .count();
    }

    @Override
    public boolean record(UUID accountId, UUID readingId, String topic, Instant at) {
      return rows.putIfAbsent(readingId, new Row(accountId, readingId, topic, at, null)) == null;
    }

    @Override
    public void markRefunded(UUID readingId, Instant at) {
      rows.computeIfPresent(
          readingId,
          (id, r) ->
              r.refundedAt() != null
                  ? r
                  : new Row(r.accountId(), r.readingId(), r.topic(), r.at(), at));
    }
  }

  static final class Relatives implements RelativeRepositoryPort {
    final Map<UUID, StoredRelative> rows = new java.util.LinkedHashMap<>();
    final Map<UUID, UUID> owners = new HashMap<>();
    final Map<UUID, Instant> lockedAt = new HashMap<>();

    private boolean owned(UUID accountId, UUID id) {
      return accountId.equals(owners.get(id));
    }

    private StoredRelative withLock(StoredRelative r) {
      return new StoredRelative(
          r.id(),
          r.relation(),
          r.label(),
          r.birthEnc(),
          r.keyId(),
          r.calendar(),
          lockedAt.containsKey(r.id()));
    }

    @Override
    public List<StoredRelative> list(UUID accountId) {
      return rows.values().stream()
          .filter(r -> owned(accountId, r.id()))
          .map(this::withLock)
          .toList();
    }

    @Override
    public Optional<StoredRelative> find(UUID accountId, UUID id) {
      return owned(accountId, id) ? Optional.of(withLock(rows.get(id))) : Optional.empty();
    }

    @Override
    public int count(UUID accountId) {
      return list(accountId).size();
    }

    @Override
    public void insert(UUID accountId, StoredRelative relative, Instant now) {
      rows.put(relative.id(), relative);
      owners.put(relative.id(), accountId);
    }

    @Override
    public void update(UUID accountId, StoredRelative relative, Instant now) {
      if (owned(accountId, relative.id())) {
        rows.put(relative.id(), relative);
      }
    }

    @Override
    public void delete(UUID accountId, UUID id) {
      if (owned(accountId, id)) {
        rows.remove(id);
        owners.remove(id);
        lockedAt.remove(id);
      }
    }

    @Override
    public void lockBirth(UUID accountId, UUID id, Instant now) {
      if (owned(accountId, id)) {
        lockedAt.putIfAbsent(id, now);
      }
    }
  }
}
