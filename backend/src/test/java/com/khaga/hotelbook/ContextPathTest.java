package com.khaga.hotelbook;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * The service is reached through nginx:
 *
 * <pre>
 * location /api/ { proxy_pass http://host.docker.internal:8080/api/; }
 * </pre>
 *
 * That proxy_pass ends in {@code /api/}, so the prefix is forwarded rather than
 * stripped and every request lands here as {@code /api/v1/...}.
 *
 * <p>This runs over a real port on purpose. {@code EndpointsTest} uses MockMvc,
 * which dispatches straight into the handler mapping and ignores
 * {@code server.servlet.context-path} entirely — it would pass whether the
 * context path were {@code /api}, missing, or nonsense. Only a servlet
 * container actually mounts the application somewhere, so only this test can
 * tell whether nginx will reach it.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:hotelbook-ctx;DB_CLOSE_DELAY=-1",
                "backup.storage-dir=./target/test-backups-ctx",
                "admin.api-key=test-admin-key",
        })
class ContextPathTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    /**
     * Deliberately asserts a 200, not a 404.
     *
     * A 404 would prove nothing here: an unprovisioned hotel and an application
     * that is not mounted at all both answer 404, so a test written that way
     * passes whether or not the context path works. Only a real answer from the
     * licence handler can distinguish them.
     */
    @Test
    void theApiIsMountedUnderApi() {
        provision("mounted-hotel");

        ResponseEntity<String> response = rest.getForEntity(
                url("/api/v1/license?hotelId=mounted-hotel&deviceId=d1"), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("ACTIVE");
    }

    @Test
    void theOldUnprefixedPathIsGone() {
        provision("prefixed-only");

        // The same request that answers under /api must not answer without it;
        // two live routes would mean one of them bypasses the key guards.
        ResponseEntity<String> response = rest.getForEntity(
                url("/v1/license?hotelId=prefixed-only&deviceId=d1"), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).doesNotContain("ACTIVE");
    }

    private void provision(String hotelId) {
        ResponseEntity<String> created = rest.exchange(
                org.springframework.http.RequestEntity
                        .post(java.net.URI.create(url("/api/v1/admin/hotels")))
                        .header("Authorization", "Bearer test-admin-key")
                        .header("Content-Type", "application/json")
                        .body("{\"hotelId\":\"" + hotelId + "\",\"name\":\"" + hotelId + "\"}"),
                String.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    /**
     * The interceptor patterns are written without the {@code /api} prefix,
     * because they match the path within the application. Getting that wrong
     * would leave administration open to anyone, so it is asserted here rather
     * than reasoned about.
     */
    @Test
    void administrationIsStillGuardedBehindThePrefix() {
        ResponseEntity<String> noKey =
                rest.getForEntity(url("/api/v1/admin/hotels"), String.class);
        assertThat(noKey.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> wrongKey = rest.exchange(
                org.springframework.http.RequestEntity
                        .get(java.net.URI.create(url("/api/v1/admin/hotels")))
                        .header("Authorization", "Bearer not-the-key")
                        .build(),
                String.class);
        assertThat(wrongKey.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void backupsAreStillGuardedBehindThePrefix() {
        ResponseEntity<String> response =
                rest.getForEntity(url("/api/v1/backups"), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void administrationAnswersWithTheRightKey() {
        ResponseEntity<String> response = rest.exchange(
                org.springframework.http.RequestEntity
                        .get(java.net.URI.create(url("/api/v1/admin/hotels")))
                        .header("Authorization", "Bearer test-admin-key")
                        .build(),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
