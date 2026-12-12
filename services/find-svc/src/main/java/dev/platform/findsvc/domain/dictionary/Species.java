package dev.platform.findsvc.domain.dictionary;

import java.util.List;

public record Species(String code, String label, List<String> synonyms, List<Entry> breeds) {}
