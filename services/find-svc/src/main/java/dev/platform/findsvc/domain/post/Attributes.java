package dev.platform.findsvc.domain.post;

/** The domain-specific part of a post; the record type must match the post's domain. */
public sealed interface Attributes permits LostItemAttrs, PetAttrs, PurposeAttrs, RoommateAttrs {

  PostDomain domain();
}
