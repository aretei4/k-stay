package com.khaga.hotelbook.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.khaga.hotelbook.license.HotelRepository;

/**
 * Bearer-token checks, kept deliberately small: two kinds of caller, no sessions.
 *
 *   /v1/backups/**  a hotel's own key. The hotel id comes from the key, never
 *                   from the request, so one hotel cannot read another's files.
 *   /v1/admin/**    the operator key from ADMIN_API_KEY.
 *
 * /v1/license is open: it discloses only what the caller already knows, and the
 * app has no key at the point it asks.
 */
public final class ApiKeys {

    public static final String HOTEL_ID_ATTRIBUTE = "hotelbook.hotelId";

    private ApiKeys() {
    }

    /** 32 random bytes, url-safe. What you hand a hotel when you provision it. */
    public static String generate() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String bearer(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String value = header.substring(7).trim();
        return value.isEmpty() ? null : value;
    }

    /** Length-independent comparison, so a wrong key leaks nothing through timing. */
    static boolean matches(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    @Component
    public static class HotelKeyInterceptor implements HandlerInterceptor {

        private final HotelRepository hotels;

        public HotelKeyInterceptor(HotelRepository hotels) {
            this.hotels = hotels;
        }

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            String key = bearer(request);
            var hotel = key == null ? java.util.Optional.<com.khaga.hotelbook.license.Hotel>empty()
                    : hotels.byApiKey(key);
            if (hotel.isEmpty()) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return false;
            }
            // A suspended hotel can still read and delete its own backups, but
            // cannot add to them; getting your data out is never cut off.
            request.setAttribute(HOTEL_ID_ATTRIBUTE, hotel.get().hotelId());
            request.setAttribute("hotelbook.access", hotel.get().access());
            return true;
        }
    }

    @Component
    public static class AdminKeyInterceptor implements HandlerInterceptor {

        private final String adminKey;

        public AdminKeyInterceptor(@Value("${admin.api-key:}") String adminKey) {
            this.adminKey = adminKey;
        }

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            // No key configured means no administration, rather than open house.
            if (adminKey == null || adminKey.isBlank() || !matches(adminKey, bearer(request))) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return false;
            }
            return true;
        }
    }

    @Component
    public static class Registration implements WebMvcConfigurer {

        private final HotelKeyInterceptor hotelKey;
        private final AdminKeyInterceptor adminKey;

        public Registration(HotelKeyInterceptor hotelKey, AdminKeyInterceptor adminKey) {
            this.hotelKey = hotelKey;
            this.adminKey = adminKey;
        }

        /**
         * These patterns carry no {@code /api} prefix on purpose.
         *
         * Interceptor paths are matched against the path within the
         * application, after the servlet context path has been removed, so a
         * request for {@code /api/v1/admin/hotels} is matched as
         * {@code /v1/admin/hotels}. Adding the prefix here would silently match
         * nothing and leave administration unguarded, which is why
         * {@code EndpointsTest} asserts a 401 over a real port rather than
         * trusting this to stay right.
         */
        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(hotelKey).addPathPatterns("/v1/backups/**");
            registry.addInterceptor(adminKey).addPathPatterns("/v1/admin/**");
        }
    }
}
