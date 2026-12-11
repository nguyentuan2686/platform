package dev.platform.findsvc.domain.place;

/** One search hit; for a new province newCode/newName repeat its own code and name. */
public record ProvinceMatch(
    String code, String name, String newCode, String newName, boolean old) {}
