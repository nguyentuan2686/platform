package dev.platform.findsvc.domain.dictionary;

import dev.platform.findsvc.domain.post.PurposeKind;
import java.util.List;

public record Topic(
    String code, String label, List<String> synonyms, PurposeKind kind, List<Topic> subtopics) {}
