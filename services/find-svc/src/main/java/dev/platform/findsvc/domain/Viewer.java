package dev.platform.findsvc.domain;

import java.util.UUID;

/** The authenticated find account making a request. */
public record Viewer(UUID accountId) {}
