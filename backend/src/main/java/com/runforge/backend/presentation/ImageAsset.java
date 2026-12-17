package com.runforge.backend.presentation;

/** A validated Wikimedia image and the attribution supplied by Commons. */
public record ImageAsset(
        byte[] bytes,
        String sourceUrl,
        String title,
        String author,
        String license,
        String licenseUrl
) {
    public ImageAsset {
        bytes = bytes == null ? new byte[0] : bytes.clone();
        sourceUrl = clean(sourceUrl);
        title = clean(title);
        author = clean(author);
        license = clean(license);
        licenseUrl = clean(licenseUrl);
    }

    @Override
    public byte[] bytes() {
        return bytes.clone();
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
