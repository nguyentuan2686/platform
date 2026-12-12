package dev.platform.identity.adapter.config;

import dev.platform.identity.adapter.out.crypto.AesGcmBirthCipherAdapter;
import dev.platform.identity.adapter.out.crypto.Argon2PasswordHasher;
import dev.platform.identity.adapter.out.crypto.HmacClientKeyer;
import dev.platform.identity.adapter.out.mail.SmtpMailerAdapter;
import dev.platform.identity.adapter.out.oidc.DisabledOidcAdapter;
import dev.platform.identity.adapter.out.oidc.FacebookOauthAdapter;
import dev.platform.identity.adapter.out.oidc.NimbusOidcAdapter;
import dev.platform.identity.adapter.out.persistence.JdbcAccountRepository;
import dev.platform.identity.adapter.out.persistence.JdbcAccountTokenRepository;
import dev.platform.identity.adapter.out.persistence.JdbcAdminUseRepository;
import dev.platform.identity.adapter.out.persistence.JdbcAstroProfileRepository;
import dev.platform.identity.adapter.out.persistence.JdbcCredentialRepository;
import dev.platform.identity.adapter.out.persistence.JdbcLedgerRepository;
import dev.platform.identity.adapter.out.persistence.JdbcMagicLinkRepository;
import dev.platform.identity.adapter.out.persistence.JdbcOidcLoginRepository;
import dev.platform.identity.adapter.out.persistence.JdbcProfileRepository;
import dev.platform.identity.adapter.out.persistence.JdbcSessionRepository;
import dev.platform.identity.adapter.out.persistence.JdbcShareRepository;
import dev.platform.identity.adapter.out.persistence.JdbcThrottleRepository;
import dev.platform.identity.adapter.out.turnstile.TurnstileAdapter;
import dev.platform.identity.application.AccountContactUseCase;
import dev.platform.identity.application.AccountMergePort;
import dev.platform.identity.application.AccountNotFoundException;
import dev.platform.identity.application.AccountRecoveryUseCase;
import dev.platform.identity.application.AccountRepositoryPort;
import dev.platform.identity.application.AccountTokenRepositoryPort;
import dev.platform.identity.application.AstroBirthCipherPort;
import dev.platform.identity.application.AstroProfileRepositoryPort;
import dev.platform.identity.application.AstroProfileUseCase;
import dev.platform.identity.application.AuthThrottles;
import dev.platform.identity.application.BirthCipherPort;
import dev.platform.identity.application.CredentialRepositoryPort;
import dev.platform.identity.application.EntitlementGrantPort;
import dev.platform.identity.application.EntitlementUseCase;
import dev.platform.identity.application.GuestUseCase;
import dev.platform.identity.application.HumanCheckPort;
import dev.platform.identity.application.LedgerPort;
import dev.platform.identity.application.MagicLinkRepositoryPort;
import dev.platform.identity.application.MagicLinkUseCase;
import dev.platform.identity.application.MailerPort;
import dev.platform.identity.application.OidcLoginRepositoryPort;
import dev.platform.identity.application.OidcLoginUseCase;
import dev.platform.identity.application.OidcPort;
import dev.platform.identity.application.PasswordAuthUseCase;
import dev.platform.identity.application.PasswordHasherPort;
import dev.platform.identity.application.PaymentGrantUseCase;
import dev.platform.identity.application.ProcessedEventPort;
import dev.platform.identity.application.ProfileRepositoryPort;
import dev.platform.identity.application.ProfileUseCase;
import dev.platform.identity.application.SessionRepositoryPort;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.application.ShareRepositoryPort;
import dev.platform.identity.application.ShareUseCase;
import dev.platform.identity.application.SiteMailSettings;
import dev.platform.identity.domain.AdminPolicy;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.PasswordPolicy;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.SiteMail;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.util.backoff.ExponentialBackOff;

/** Wires the framework-free application services to their adapters. */
@Configuration(proxyBeanMethods = false)
class IdentityConfiguration {

  private static final Logger log = LoggerFactory.getLogger(IdentityConfiguration.class);

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  SecureRandom secureRandom() {
    return new SecureRandom();
  }

  @Bean
  AccountRepositoryPort accountRepository(JdbcClient jdbc) {
    return new JdbcAccountRepository(jdbc);
  }

  @Bean
  SessionRepositoryPort sessionRepository(JdbcClient jdbc) {
    return new JdbcSessionRepository(jdbc);
  }

  @Bean
  MagicLinkRepositoryPort magicLinkRepository(JdbcClient jdbc) {
    return new JdbcMagicLinkRepository(jdbc);
  }

  /**
   * The sender, link base and brand of each site's mails. Fails startup when an astro or find value
   * is blank: their mails must never go out from another site's sender or link to its site.
   */
  @Bean
  SiteMailSettings siteMailSettings(
      @Value("${identity.web-base-url}") String webBaseUrl,
      @Value("${identity.mail.from}") String from,
      @Value("${identity.astro.web-base-url:}") String astroWebBaseUrl,
      @Value("${identity.astro.mail-from:}") String astroFrom,
      @Value("${identity.astro.brand:Star Keeper}") String astroBrand,
      @Value("${identity.find.web-base-url:}") String findWebBaseUrl,
      @Value("${identity.find.mail-from:}") String findFrom,
      @Value("${identity.find.brand:Find Anything}") String findBrand) {
    return siteMail(
        webBaseUrl,
        from,
        astroWebBaseUrl,
        astroFrom,
        astroBrand,
        findWebBaseUrl,
        findFrom,
        findBrand);
  }

  static SiteMailSettings siteMail(
      String webBaseUrl,
      String from,
      String astroWebBaseUrl,
      String astroFrom,
      String astroBrand,
      String findWebBaseUrl,
      String findFrom,
      String findBrand) {
    requireSet(astroWebBaseUrl, "ASTRO_WEB_BASE_URL");
    requireSet(astroFrom, "ASTRO_MAIL_FROM");
    requireSet(astroBrand, "ASTRO_BRAND");
    requireSet(findWebBaseUrl, "FIND_WEB_BASE_URL");
    requireSet(findFrom, "FIND_MAIL_FROM");
    requireSet(findBrand, "FIND_BRAND");
    if (astroFrom.strip().equalsIgnoreCase(from.strip())) {
      throw new IllegalStateException("ASTRO_MAIL_FROM must differ from MAIL_FROM");
    }
    if (findFrom.strip().equalsIgnoreCase(from.strip())
        || findFrom.strip().equalsIgnoreCase(astroFrom.strip())) {
      throw new IllegalStateException(
          "FIND_MAIL_FROM must differ from MAIL_FROM and ASTRO_MAIL_FROM");
    }
    return new SiteMailSettings(
        new SiteMail(from, URI.create(webBaseUrl), null),
        new SiteMail(astroFrom.strip(), URI.create(astroWebBaseUrl.strip()), astroBrand.strip()),
        new SiteMail(findFrom.strip(), URI.create(findWebBaseUrl.strip()), findBrand.strip()));
  }

  private static void requireSet(String value, String env) {
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(env + " must be set");
    }
  }

  @Bean
  MailerPort mailer(JavaMailSender sender, SiteMailSettings sites) {
    return new SmtpMailerAdapter(sender, sites);
  }

  /** Fails startup when PROFILE_ENC_KEY is missing or is not base64 of 32 bytes. */
  @Bean
  AesGcmBirthCipherAdapter birthCipher(
      @Value("${identity.profile.enc-key:}") String key, SecureRandom random) {
    return new AesGcmBirthCipherAdapter(key, random);
  }

  @Bean
  ProfileRepositoryPort profileRepository(JdbcClient jdbc) {
    return new JdbcProfileRepository(jdbc);
  }

  @Bean
  ProfileUseCase profileUseCase(
      ProfileRepositoryPort profiles,
      SessionRepositoryPort sessions,
      BirthCipherPort cipher,
      Clock clock,
      TransactionOperations tx) {
    return new ProfileUseCase(profiles, sessions, cipher, clock, tx);
  }

  @Bean
  AstroProfileRepositoryPort astroProfileRepository(JdbcClient jdbc) {
    return new JdbcAstroProfileRepository(jdbc);
  }

  @Bean
  AstroProfileUseCase astroProfileUseCase(
      AstroProfileRepositoryPort profiles,
      ProfileRepositoryPort accountLock,
      SessionRepositoryPort sessions,
      AstroBirthCipherPort cipher,
      Clock clock,
      TransactionOperations tx) {
    return new AstroProfileUseCase(profiles, accountLock, sessions, cipher, clock, tx);
  }

  @Bean
  AccountContactUseCase accountContactUseCase(AccountRepositoryPort accounts) {
    return new AccountContactUseCase(accounts);
  }

  @Bean
  AccountMergePort accountMerge(
      AccountRepositoryPort accounts, ProfileUseCase tuvi, AstroProfileUseCase astro) {
    return (guestId, accountId) -> {
      Site site = accounts.siteOf(accountId).orElseThrow(AccountNotFoundException::new);
      switch (site) {
        case ASTRO -> astro.mergeGuest(guestId, accountId);
        case TUVI -> tuvi.mergeGuest(guestId, accountId);
        case FIND -> {
          // Find has no guest data to carry over.
        }
      }
    };
  }

  @Bean
  ShareRepositoryPort shareRepository(JdbcClient jdbc) {
    return new JdbcShareRepository(jdbc);
  }

  @Bean
  ShareUseCase shareUseCase(
      ShareRepositoryPort shares,
      BirthCipherPort cipher,
      Clock clock,
      SecureRandom random,
      TransactionOperations tx) {
    return new ShareUseCase(shares, cipher, clock, random, tx);
  }

  @Bean
  JdbcLedgerRepository ledgerRepository(JdbcClient jdbc) {
    return new JdbcLedgerRepository(jdbc);
  }

  /** Also the {@code EntitlementGrantPort}: the one-time signup bonus is a ledger entry. */
  @Bean
  EntitlementUseCase entitlementUseCase(
      LedgerPort ledger,
      ProfileRepositoryPort profiles,
      AstroProfileRepositoryPort astroProfiles,
      AccountRepositoryPort accounts,
      CredentialRepositoryPort credentials,
      AdminPolicy admins,
      JdbcClient jdbc,
      Clock clock,
      TransactionOperations tx) {
    return new EntitlementUseCase(
        ledger,
        profiles,
        astroProfiles,
        accounts,
        credentials,
        admins,
        new JdbcAdminUseRepository(jdbc),
        clock,
        tx);
  }

  /**
   * Admins (questions not charged, hidden daily cap): tử vi accounts listed by username or verified
   * email in env only. A malformed entry fails startup; only the counts are logged.
   */
  @Bean
  AdminPolicy adminPolicy(
      @Value("${identity.admin.usernames:}") String usernames,
      @Value("${identity.admin.emails:}") String emails,
      @Value("${identity.admin.find-usernames:}") String findUsernames,
      @Value("${identity.admin.find-emails:}") String findEmails,
      @Value("${identity.admin.daily-cap:200}") int dailyCap) {
    AdminPolicy policy = AdminPolicy.parse(usernames, emails, findUsernames, findEmails, dailyCap);
    if (!policy.empty()) {
      log.info("admin accounts configured {}", policy);
    }
    return policy;
  }

  @Bean
  PaymentGrantUseCase paymentGrantUseCase(
      LedgerPort ledger, ProcessedEventPort processed, Clock clock, TransactionOperations tx) {
    return new PaymentGrantUseCase(ledger, processed, clock, tx);
  }

  /**
   * Contract errors (unknown product or account, bad envelope) go straight to {@code <topic>.DLT}.
   * Anything else (database down, lock timeout) is retried with exponential backoff and no retry
   * limit, so an outage pauses consumption instead of discarding paid grants.
   */
  @Bean
  CommonErrorHandler kafkaErrorHandler(
      KafkaTemplate<?, ?> template,
      @Value("${identity.kafka.retry.initial:1s}") Duration initial,
      @Value("${identity.kafka.retry.max:60s}") Duration max) {
    DeadLetterPublishingRecoverer recoverer =
        new DeadLetterPublishingRecoverer(
            template, (record, ex) -> new TopicPartition(record.topic() + ".DLT", -1));
    ExponentialBackOff backOff = new ExponentialBackOff(initial.toMillis(), 2.0);
    backOff.setMaxInterval(max.toMillis());
    DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
    handler.addNotRetryableExceptions(
        IllegalArgumentException.class, AccountNotFoundException.class);
    return handler;
  }

  @Bean
  OidcLoginRepositoryPort oidcLoginRepository(JdbcClient jdbc) {
    return new JdbcOidcLoginRepository(jdbc);
  }

  /** Google when a client id is configured; otherwise a port that answers "not configured". */
  static OidcPort googlePort(String issuer, String clientId, String clientSecret, Clock clock) {
    if (clientId.isBlank()) {
      return new DisabledOidcAdapter(LoginProvider.GOOGLE);
    }
    return new NimbusOidcAdapter(URI.create(issuer), clientId, clientSecret, clock);
  }

  /** Facebook needs the app id and the secret; either missing = disabled, with one WARN. */
  static OidcPort facebookPort(String appId, String appSecret, String dialog, String graph) {
    if (appId.isBlank() || appSecret.isBlank()) {
      log.warn("facebook login disabled: OIDC_FACEBOOK_APP_ID or FACEBOOK_APP_SECRET is not set");
      return new DisabledOidcAdapter(LoginProvider.FACEBOOK);
    }
    return new FacebookOauthAdapter(appId, appSecret, URI.create(dialog), URI.create(graph));
  }

  static Set<URI> redirects(String commaSeparated) {
    return Arrays.stream(commaSeparated.split(","))
        .map(String::strip)
        .filter(s -> !s.isEmpty())
        .map(URI::create)
        .collect(Collectors.toUnmodifiableSet());
  }

  @Bean
  OidcLoginUseCase googleLogin(
      AccountRepositoryPort accounts,
      SessionRepositoryPort sessions,
      OidcLoginRepositoryPort logins,
      AccountMergePort merges,
      EntitlementGrantPort grants,
      Clock clock,
      SecureRandom random,
      TransactionOperations tx,
      CredentialRepositoryPort credentials,
      @Value("${identity.oidc.google.issuer}") String issuer,
      @Value("${identity.oidc.google.client-id}") String clientId,
      @Value("${identity.oidc.google.client-secret}") String clientSecret,
      @Value("${identity.oidc.google.redirect-uris}") String redirectUris,
      @Value("${identity.oidc.google.astro-redirect-uris}") String astroRedirectUris,
      @Value("${identity.oidc.google.find-redirect-uris:}") String findRedirectUris) {
    return new OidcLoginUseCase(
        accounts,
        sessions,
        logins,
        googlePort(issuer, clientId, clientSecret, clock),
        merges,
        grants,
        clock,
        random,
        Map.of(
            Site.TUVI,
            redirects(redirectUris),
            Site.ASTRO,
            redirects(astroRedirectUris),
            Site.FIND,
            redirects(findRedirectUris)),
        tx,
        credentials);
  }

  @Bean
  OidcLoginUseCase facebookLogin(
      AccountRepositoryPort accounts,
      SessionRepositoryPort sessions,
      OidcLoginRepositoryPort logins,
      AccountMergePort merges,
      EntitlementGrantPort grants,
      Clock clock,
      SecureRandom random,
      TransactionOperations tx,
      CredentialRepositoryPort credentials,
      @Value("${identity.oidc.facebook.app-id}") String appId,
      @Value("${identity.oidc.facebook.app-secret}") String appSecret,
      @Value("${identity.oidc.facebook.dialog-url}") String dialog,
      @Value("${identity.oidc.facebook.graph-url}") String graph,
      @Value("${identity.oidc.facebook.redirect-uris}") String redirectUris,
      @Value("${identity.oidc.facebook.astro-redirect-uris}") String astroRedirectUris,
      @Value("${identity.oidc.facebook.find-redirect-uris:}") String findRedirectUris) {
    return new OidcLoginUseCase(
        accounts,
        sessions,
        logins,
        facebookPort(appId, appSecret, dialog, graph),
        merges,
        grants,
        clock,
        random,
        Map.of(
            Site.TUVI,
            redirects(redirectUris),
            Site.ASTRO,
            redirects(astroRedirectUris),
            Site.FIND,
            redirects(findRedirectUris)),
        tx,
        credentials);
  }

  @Bean
  CredentialRepositoryPort credentialRepository(JdbcClient jdbc) {
    return new JdbcCredentialRepository(jdbc);
  }

  @Bean
  AccountTokenRepositoryPort accountTokenRepository(JdbcClient jdbc) {
    return new JdbcAccountTokenRepository(jdbc);
  }

  @Bean
  PasswordHasherPort passwordHasher(
      @Value("${identity.password.hash-permits:4}") int permits,
      @Value("${identity.password.hash-wait:5s}") Duration wait) {
    return new Argon2PasswordHasher(permits, wait);
  }

  /** The common-password list ships in the jar (one lower-cased password per line). */
  @Bean
  PasswordPolicy passwordPolicy() throws IOException {
    try (InputStream in =
        IdentityConfiguration.class.getResourceAsStream("/common-passwords.txt")) {
      if (in == null) {
        throw new IllegalStateException("common-passwords.txt is missing from the classpath");
      }
      Set<String> list =
          new String(in.readAllBytes(), StandardCharsets.UTF_8)
              .lines()
              .filter(l -> !l.isBlank() && !l.startsWith("#"))
              .collect(Collectors.toUnmodifiableSet());
      return new PasswordPolicy(list);
    }
  }

  /** Turnstile when a secret is configured; otherwise every check passes, with one WARN. */
  @Bean
  HumanCheckPort humanCheck(
      @Value("${identity.turnstile.secret:}") String secret,
      @Value("${identity.turnstile.verify-url}") String verifyUrl) {
    HumanCheckPort check = new TurnstileAdapter(secret, URI.create(verifyUrl));
    if (!check.enabled()) {
      log.warn("turnstile disabled: TURNSTILE_SECRET is not set, sign-up and login skip the check");
    }
    return check;
  }

  @Bean
  AuthThrottles authThrottles(
      JdbcClient jdbc,
      Clock clock,
      TransactionOperations tx,
      @Value("${identity.profile.enc-key:}") String encKey) {
    return new AuthThrottles(
        new JdbcThrottleRepository(jdbc),
        new HmacClientKeyer(encKey, HmacClientKeyer.THROTTLE_LABEL),
        clock,
        tx);
  }

  @Bean
  AccountRecoveryUseCase accountRecoveryUseCase(
      AccountRepositoryPort accounts,
      CredentialRepositoryPort credentials,
      AccountTokenRepositoryPort tokens,
      MagicLinkRepositoryPort magicLinks,
      SessionRepositoryPort sessions,
      MailerPort mailer,
      PasswordHasherPort hasher,
      PasswordPolicy policy,
      HumanCheckPort humanCheck,
      AuthThrottles throttles,
      AccountMergePort merges,
      Clock clock,
      SecureRandom random,
      TransactionOperations tx,
      SiteMailSettings siteMail,
      @Value("${identity.mail.daily-cap}") int dailyCap,
      @Value("${identity.profile.enc-key:}") String encKey) {
    return new AccountRecoveryUseCase(
        accounts,
        credentials,
        tokens,
        magicLinks,
        sessions,
        mailer,
        hasher,
        policy,
        humanCheck,
        throttles,
        merges,
        new HmacClientKeyer(encKey),
        clock,
        random,
        siteMail,
        dailyCap,
        tx);
  }

  @Bean
  PasswordAuthUseCase passwordAuthUseCase(
      AccountRepositoryPort accounts,
      CredentialRepositoryPort credentials,
      SessionRepositoryPort sessions,
      PasswordHasherPort hasher,
      PasswordPolicy policy,
      HumanCheckPort humanCheck,
      AuthThrottles throttles,
      AccountMergePort merges,
      EntitlementGrantPort grants,
      AccountRecoveryUseCase recovery,
      Clock clock,
      SecureRandom random,
      TransactionOperations tx) {
    return new PasswordAuthUseCase(
        accounts,
        credentials,
        sessions,
        hasher,
        policy,
        humanCheck,
        throttles,
        merges,
        grants,
        recovery,
        clock,
        random,
        tx);
  }

  @Bean
  GuestUseCase guestUseCase(SessionRepositoryPort sessions, Clock clock, SecureRandom random) {
    return new GuestUseCase(sessions, clock, random);
  }

  @Bean
  SessionUseCase sessionUseCase(
      SessionRepositoryPort sessions,
      AccountRepositoryPort accounts,
      Clock clock,
      CredentialRepositoryPort credentials) {
    return new SessionUseCase(sessions, accounts, clock, credentials);
  }

  @Bean
  MagicLinkUseCase magicLinkUseCase(
      AccountRepositoryPort accounts,
      SessionRepositoryPort sessions,
      MagicLinkRepositoryPort links,
      MailerPort mailer,
      AccountMergePort merges,
      EntitlementGrantPort grants,
      Clock clock,
      SecureRandom random,
      SiteMailSettings siteMail,
      @Value("${identity.mail.daily-cap}") int dailyCap,
      @Value("${identity.profile.enc-key:}") String encKey) {
    return new MagicLinkUseCase(
        accounts,
        sessions,
        links,
        mailer,
        merges,
        grants,
        clock,
        random,
        siteMail,
        dailyCap,
        new HmacClientKeyer(encKey));
  }
}
