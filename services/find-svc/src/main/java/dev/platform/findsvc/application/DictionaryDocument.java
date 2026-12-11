package dev.platform.findsvc.application;

import dev.platform.findsvc.domain.dictionary.Dictionary;

/** The loaded dictionary plus the merged JSON document served to clients (carries the version). */
public record DictionaryDocument(Dictionary dictionary, String json) {}
