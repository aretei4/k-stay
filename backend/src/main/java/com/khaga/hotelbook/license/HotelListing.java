package com.khaga.hotelbook.license;

/**
 * A hotel as the admin console lists it.
 *
 * Separate from {@link Hotel} for one reason: this record has no api key field,
 * so the listing endpoint cannot leak one by accident. {@link Hotel} carries the
 * key because provisioning has to return it once.
 *
 * @param lastSeenAt when a phone of this hotel last asked about its licence, or
 *                   null if none ever has. This is the figure that says whether
 *                   a licence is doing anything: {@code updatedAt} only records
 *                   when the operator last changed the setting, and a hotel that
 *                   cannot reach the server keeps running on its cached answer.
 * @param deviceCount distinct devices that have ever checked in.
 */
public record HotelListing(
        String hotelId,
        String name,
        String access,
        String message,
        Long validUntil,
        long updatedAt,
        Long lastSeenAt,
        int deviceCount
) {
}
