package dev.platform.findsvc.domain.dictionary;

import java.util.List;

/** One dictionary row; group and related only mean something for item categories. */
public record Entry(
    String code, String label, List<String> synonyms, String group, List<String> related) {}
