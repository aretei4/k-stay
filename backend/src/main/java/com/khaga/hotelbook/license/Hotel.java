package com.khaga.hotelbook.license;

/** One licensed hotel. The api_key is what its phone sends for backup calls. */
public record Hotel(
        String hotelId,
        String name,
        String apiKey,
        String access,
        String message,
        Long validUntil,
        long createdAt,
        long updatedAt
) {
    /** The three states the app understands; anything else is a server bug. */
    public static boolean isKnownAccess(String value) {
        return "ACTIVE".equals(value) || "READ_ONLY".equals(value) || "DISABLED".equals(value);
    }
}
