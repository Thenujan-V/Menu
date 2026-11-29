package lk.qrmenu.restaurant.dto;

/** Response after a slug change. {@code previousSlug} is the one just rotated into history. */
public record SlugChangeResponse(String slug, String previousSlug) {}
