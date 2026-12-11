package dev.platform.findsvc.domain.post;

/** EXPIRED is computed on read from expires_at; HIDDEN is set by moderation. */
public enum PostStatus {
  OPEN,
  RESOLVED,
  EXPIRED,
  HIDDEN
}
