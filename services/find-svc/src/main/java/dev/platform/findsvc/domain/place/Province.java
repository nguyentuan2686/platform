package dev.platform.findsvc.domain.place;

import java.util.List;

/** A province after the 2025 merger; mergedFrom lists the old province codes it absorbed. */
public record Province(String code, String name, List<String> aliases, List<String> mergedFrom) {}
