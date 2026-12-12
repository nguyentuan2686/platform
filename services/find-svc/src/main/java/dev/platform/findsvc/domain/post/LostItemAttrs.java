package dev.platform.findsvc.domain.post;

/** A lost or found item; category is a dictionary item code. Document numbers never live here. */
public record LostItemAttrs(String category, String color, String material, String brand)
    implements Attributes {

  @Override
  public PostDomain domain() {
    return PostDomain.LOST_ITEM;
  }
}
