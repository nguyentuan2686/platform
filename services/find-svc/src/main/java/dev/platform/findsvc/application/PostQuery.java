package dev.platform.findsvc.application;

import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.Side;
import java.time.Instant;

/** A list request as the repository sees it; null filters match everything. */
public record PostQuery(
    PostDomain domain, Side side, String provinceNew, PostCursor after, int limit, Instant now) {}
