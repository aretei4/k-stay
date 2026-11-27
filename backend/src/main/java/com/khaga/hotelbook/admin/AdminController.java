package com.khaga.hotelbook.admin;

import com.khaga.hotelbook.license.Hotel;
import com.khaga.hotelbook.license.HotelListing;
import com.khaga.hotelbook.license.HotelRepository;
import com.khaga.hotelbook.security.ApiKeys;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provisioning and the suspend switch. Guarded by ADMIN_API_KEY.
 *
 * This is how a licence is actually managed: create the hotel, hand its key to
 * the phone once, and change access when the money does or does not arrive.
 */
@RestController
@RequestMapping("/v1/admin")
public class AdminController {

    private static final Logger log = LoggerFactory.getLogger(AdminController.class);

    private final HotelRepository hotels;

    public AdminController(HotelRepository hotels) {
        this.hotels = hotels;
    }

    @GetMapping("/hotels")
    public List<Map<String, Object>> list() {
        return hotels.listing().stream().map(AdminController::summary).toList();
    }

    /** Creates a hotel and returns its api key. The key is shown here once. */
    @PostMapping("/hotels")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, String> body) {
        String hotelId = body.get("hotelId");
        String name = body.getOrDefault("name", "");
        if (hotelId == null || hotelId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "hotelId is required"));
        }
        if (hotels.byId(hotelId).isPresent()) {
            return ResponseEntity.status(409).body(Map.of("error", "hotel already exists"));
        }

        long now = System.currentTimeMillis();
        String apiKey = ApiKeys.generate();
        hotels.insert(new Hotel(hotelId, name, apiKey, "ACTIVE", null, null, now, now));
        log.info("provisioned hotel '{}'", hotelId);

        return ResponseEntity.ok(Map.of("hotelId", hotelId, "name", name, "apiKey", apiKey, "access", "ACTIVE"));
    }

    /** The suspend switch: ACTIVE, READ_ONLY or DISABLED, with an optional message. */
    @PutMapping("/hotels/{hotelId}/access")
    public ResponseEntity<Map<String, Object>> setAccess(
            @PathVariable String hotelId,
            @RequestBody Map<String, Object> body) {

        String access = String.valueOf(body.getOrDefault("access", "")).trim().toUpperCase();
        if (!Hotel.isKnownAccess(access)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "access must be ACTIVE, READ_ONLY or DISABLED"));
        }

        String message = body.get("message") == null ? null : String.valueOf(body.get("message"));
        Long validUntil = body.get("validUntil") == null ? null : ((Number) body.get("validUntil")).longValue();

        int rows = hotels.updateAccess(hotelId, access, message, validUntil, System.currentTimeMillis());
        if (rows == 0) {
            return ResponseEntity.notFound().build();
        }
        log.info("hotel '{}' set to {}", hotelId, access);

        // Echo what was just set rather than re-reading the row. One less
        // query, and a response shaped by hand cannot accidentally grow an
        // api key field the way a shared mapper might.
        Map<String, Object> body2 = new java.util.LinkedHashMap<>();
        body2.put("hotelId", hotelId);
        body2.put("access", access);
        body2.put("message", message);
        body2.put("validUntil", validUntil);
        return ResponseEntity.ok(body2);
    }

    /** Never includes the api key: it is shown once, at creation. */
    private static Map<String, Object> summary(HotelListing hotel) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("hotelId", hotel.hotelId());
        map.put("name", hotel.name());
        map.put("access", hotel.access());
        map.put("message", hotel.message());
        map.put("validUntil", hotel.validUntil());
        map.put("updatedAt", hotel.updatedAt());
        map.put("lastSeenAt", hotel.lastSeenAt());
        map.put("deviceCount", hotel.deviceCount());
        return map;
    }
}
