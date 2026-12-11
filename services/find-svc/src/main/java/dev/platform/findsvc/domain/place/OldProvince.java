package dev.platform.findsvc.domain.place;

import java.util.List;

/** A province as it was before 2025-07-01, pointing at the province that now contains it. */
public record OldProvince(String code, String name, List<String> aliases, String newCode) {}
