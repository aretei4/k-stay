package com.khaga.hotelbook.license;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class HotelRepository {

    private static final RowMapper<Hotel> MAPPER = (rs, n) -> new Hotel(
            rs.getString("hotel_id"),
            rs.getString("name"),
            rs.getString("api_key"),
            rs.getString("access"),
            rs.getString("message"),
            rs.getObject("valid_until") == null ? null : rs.getLong("valid_until"),
            rs.getLong("created_at"),
            rs.getLong("updated_at"));

    private final JdbcTemplate jdbc;

    public HotelRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Hotel> byId(String hotelId) {
        return jdbc.query("SELECT * FROM hotel WHERE hotel_id = ?", MAPPER, hotelId).stream().findFirst();
    }

    public Optional<Hotel> byApiKey(String apiKey) {
        return jdbc.query("SELECT * FROM hotel WHERE api_key = ?", MAPPER, apiKey).stream().findFirst();
    }

    public List<Hotel> all() {
        return jdbc.query("SELECT * FROM hotel ORDER BY name", MAPPER);
    }

    /**
     * Every hotel with its check-in activity, for the admin console.
     *
     * A LEFT JOIN rather than a subquery per row, so one statement answers the
     * whole page. Hotels that have never been heard from still appear, with a
     * null last_seen_at -- those are the interesting ones, because a licence
     * nobody collects is a licence that is not working.
     */
    public List<HotelListing> listing() {
        return jdbc.query(
                """
                SELECT h.hotel_id, h.name, h.access, h.message, h.valid_until, h.updated_at,
                       MAX(c.checked_at)        AS last_seen_at,
                       COUNT(DISTINCT c.device_id) AS device_count
                FROM hotel h
                LEFT JOIN license_check c ON c.hotel_id = h.hotel_id
                GROUP BY h.hotel_id, h.name, h.access, h.message, h.valid_until, h.updated_at
                ORDER BY h.name
                """,
                (rs, row) -> new HotelListing(
                        rs.getString("hotel_id"),
                        rs.getString("name"),
                        rs.getString("access"),
                        rs.getString("message"),
                        (Long) rs.getObject("valid_until"),
                        rs.getLong("updated_at"),
                        (Long) rs.getObject("last_seen_at"),
                        rs.getInt("device_count")));
    }

    public void insert(Hotel hotel) {
        jdbc.update(
                "INSERT INTO hotel (hotel_id, name, api_key, access, message, valid_until, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                hotel.hotelId(), hotel.name(), hotel.apiKey(), hotel.access(),
                hotel.message(), hotel.validUntil(), hotel.createdAt(), hotel.updatedAt());
    }

    public int updateAccess(String hotelId, String access, String message, Long validUntil, long now) {
        return jdbc.update(
                "UPDATE hotel SET access = ?, message = ?, valid_until = ?, updated_at = ? WHERE hotel_id = ?",
                access, message, validUntil, now, hotelId);
    }

    public void recordCheck(String hotelId, String deviceId, Integer appBuild, String access, long at) {
        jdbc.update(
                "INSERT INTO license_check (hotel_id, device_id, app_build, access, checked_at) VALUES (?, ?, ?, ?, ?)",
                hotelId, deviceId, appBuild, access, at);
    }
}
