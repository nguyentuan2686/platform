package dev.platform.findsvc.domain.post;

/** A lost or found pet; species and breed are dictionary codes. */
public record PetAttrs(
    String species, String breed, String color, String marks, Boolean collar, String petName)
    implements Attributes {

  @Override
  public PostDomain domain() {
    return PostDomain.PET;
  }
}
