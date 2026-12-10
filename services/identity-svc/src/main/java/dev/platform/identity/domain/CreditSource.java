package dev.platform.identity.domain;

/**
 * Where a consumed unit came from, and where a refund returns it. {@code ADMIN} is an admin's free
 * question: never a ledger row, nothing to return.
 */
public enum CreditSource {
  CREDIT,
  PASS,
  ADMIN
}
