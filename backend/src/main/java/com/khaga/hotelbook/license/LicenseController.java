package com.khaga.hotelbook.license;

import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What an install is allowed to do (NFR-10).
 *
 * The response shape is the contract {@code ApiLicenseChecker} parses:
 * {@code {"access": "...", "message": "...", "validUntil": 0}}.
 *
 * A hotel this server has never heard of gets 404, not a guess. The app treats
 * any non-2xx as "could not determine" and keeps its cached status, so a hotel
 * whose record has not been created yet carries on working, and you find out
 * from the logs rather than from an angry phone call.
 */
@RestController
@RequestMapping("/v1/license")
public class LicenseController {

    private static final Logger log = LoggerFactory.getLogger(LicenseController.class);

    private final HotelRepository hotels;

    public LicenseController(HotelRepository hotels) {
        this.hotels = hotels;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> check(
            @RequestParam String hotelId,
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) Integer app) {

        var found = hotels.byId(hotelId);
        if (found.isEmpty()) {
            log.warn("licence check for unknown hotel '{}' from device '{}'", hotelId, deviceId);
            return ResponseEntity.notFound().build();
        }

        Hotel hotel = found.get();
        long now = System.currentTimeMillis();
        hotels.recordCheck(hotelId, deviceId == null ? "" : deviceId, app, hotel.access(), now);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("access", hotel.access());
        if (hotel.message() != null && !hotel.message().isBlank()) {
            body.put("message", hotel.message());
        }
        if (hotel.validUntil() != null) {
            body.put("validUntil", hotel.validUntil());
        }
        return ResponseEntity.ok(body);
    }
}
