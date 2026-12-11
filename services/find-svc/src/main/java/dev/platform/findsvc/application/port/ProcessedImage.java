package dev.platform.findsvc.application.port;

/** The stored form of an upload: a metadata-free JPEG and its pixel size. */
public record ProcessedImage(byte[] jpeg, int width, int height) {}
