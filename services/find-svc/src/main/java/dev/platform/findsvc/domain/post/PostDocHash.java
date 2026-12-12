package dev.platform.findsvc.domain.post;

/** The stored, hashed side of a document post: its category and the hashes. */
public record PostDocHash(String category, DocSecret.DocHashes hashes) {}
