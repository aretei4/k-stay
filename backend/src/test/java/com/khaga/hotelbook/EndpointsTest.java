package com.khaga.hotelbook;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The behaviour that matters: a hotel sees only its own files, an unknown hotel
 * gets 404 rather than a guess, and nothing works without the right key.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:hotelbook-test;DB_CLOSE_DELAY=-1",
        "backup.storage-dir=./target/test-backups",
        "backup.keep-per-hotel=3",
        "admin.api-key=test-admin-key",
})
@AutoConfigureMockMvc
class EndpointsTest {

    private static final String ADMIN = "Bearer test-admin-key";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private String provision(String hotelId) throws Exception {
        String body = mvc.perform(post("/v1/admin/hotels")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hotelId\":\"" + hotelId + "\",\"name\":\"" + hotelId + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("apiKey").asText();
    }

    @Test
    void anUnknownHotelIsNotGuessedAt() throws Exception {
        mvc.perform(get("/v1/license").param("hotelId", "never-seen").param("deviceId", "d1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void aProvisionedHotelIsActiveAndCanBeSuspended() throws Exception {
        provision("hotel-suspend");

        mvc.perform(get("/v1/license").param("hotelId", "hotel-suspend").param("deviceId", "d1").param("app", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access").value("ACTIVE"));

        mvc.perform(put("/v1/admin/hotels/hotel-suspend/access")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"access\":\"READ_ONLY\",\"message\":\"Renew by 30 Nov\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/v1/license").param("hotelId", "hotel-suspend").param("deviceId", "d1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access").value("READ_ONLY"))
                .andExpect(jsonPath("$.message").value("Renew by 30 Nov"));
    }

    @Test
    void anUnknownAccessValueIsRefused() throws Exception {
        provision("hotel-bad-state");

        mvc.perform(put("/v1/admin/hotels/hotel-bad-state/access")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"access\":\"SUSPENDED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void administrationNeedsTheAdminKey() throws Exception {
        mvc.perform(get("/v1/admin/hotels")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/admin/hotels").header("Authorization", "Bearer wrong"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void backupsNeedAHotelKey() throws Exception {
        mvc.perform(get("/v1/backups")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/backups").header("Authorization", "Bearer nonsense"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aBackupRoundTrips() throws Exception {
        String key = "Bearer " + provision("hotel-round-trip");
        byte[] payload = "pretend this is an encrypted zip".getBytes(StandardCharsets.UTF_8);

        String uploaded = mvc.perform(multipart("/v1/backups")
                        .file(new MockMultipartFile("file", "hotelbk.zip", "application/zip", payload))
                        .param("name", "hotelbk_1_20261124_1200_v2.zip")
                        .header("Authorization", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sizeBytes").value(payload.length))
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(uploaded).get("id").asText();

        mvc.perform(get("/v1/backups").header("Authorization", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mvc.perform(get("/v1/backups/" + id).header("Authorization", key))
                .andExpect(status().isOk())
                .andExpect(content().bytes(payload));

        mvc.perform(delete("/v1/backups/" + id).header("Authorization", key))
                .andExpect(status().isNoContent());

        mvc.perform(get("/v1/backups").header("Authorization", key))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void oneHotelCannotReachAnothersBackup() throws Exception {
        String mine = "Bearer " + provision("hotel-mine");
        String theirs = "Bearer " + provision("hotel-theirs");

        String uploaded = mvc.perform(multipart("/v1/backups")
                        .file(new MockMultipartFile("file", "b.zip", "application/zip", new byte[] {1, 2, 3}))
                        .header("Authorization", mine))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(uploaded).get("id").asText();

        mvc.perform(get("/v1/backups/" + id).header("Authorization", theirs))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/v1/backups/" + id).header("Authorization", theirs))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyTheNewestBackupsAreKept() throws Exception {
        String key = "Bearer " + provision("hotel-prune");

        for (int i = 0; i < 5; i++) {
            mvc.perform(multipart("/v1/backups")
                            .file(new MockMultipartFile("file", "b.zip", "application/zip", new byte[] {(byte) i}))
                            .param("name", "backup-" + i + ".zip")
                            .header("Authorization", key))
                    .andExpect(status().isOk());
            Thread.sleep(5); // created_at is the sort key
        }

        mvc.perform(get("/v1/backups").header("Authorization", key))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].name").value("backup-4.zip"));
    }

    @Test
    void aDisabledHotelCanStillReadButNotAdd() throws Exception {
        String key = "Bearer " + provision("hotel-disabled");

        mvc.perform(multipart("/v1/backups")
                        .file(new MockMultipartFile("file", "b.zip", "application/zip", new byte[] {9}))
                        .header("Authorization", key))
                .andExpect(status().isOk());

        mvc.perform(put("/v1/admin/hotels/hotel-disabled/access")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"access\":\"DISABLED\",\"message\":\"Subscription ended\"}"))
                .andExpect(status().isOk());

        // Getting your data out is never cut off...
        mvc.perform(get("/v1/backups").header("Authorization", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // ...but storage stops growing.
        mvc.perform(multipart("/v1/backups")
                        .file(new MockMultipartFile("file", "b.zip", "application/zip", new byte[] {8}))
                        .header("Authorization", key))
                .andExpect(status().isForbidden());
    }

    /**
     * The admin listing has to say whether a hotel is actually checking in.
     *
     * `updatedAt` only records when the operator last touched the licence, so
     * on its own it cannot distinguish a healthy hotel from one whose phones
     * have never reached the server -- which is exactly the failure worth
     * seeing.
     */
    @Test
    void theListingSaysWhetherAHotelHasEverCheckedIn() throws Exception {
        provision("quiet-hotel");
        provision("busy-hotel");

        mvc.perform(get("/v1/admin/hotels").header("Authorization", ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.hotelId=='quiet-hotel')].lastSeenAt").value(hasItem(nullValue())))
                .andExpect(jsonPath("$[?(@.hotelId=='quiet-hotel')].deviceCount").value(hasItem(0)));

        mvc.perform(get("/v1/license").param("hotelId", "busy-hotel").param("deviceId", "phone-a"))
                .andExpect(status().isOk());
        mvc.perform(get("/v1/license").param("hotelId", "busy-hotel").param("deviceId", "phone-b"))
                .andExpect(status().isOk());
        mvc.perform(get("/v1/license").param("hotelId", "busy-hotel").param("deviceId", "phone-a"))
                .andExpect(status().isOk());

        mvc.perform(get("/v1/admin/hotels").header("Authorization", ADMIN))
                .andExpect(status().isOk())
                // Two phones, three checks: the count is of devices, not calls.
                .andExpect(jsonPath("$[?(@.hotelId=='busy-hotel')].deviceCount").value(hasItem(2)))
                .andExpect(jsonPath("$[?(@.hotelId=='busy-hotel')].lastSeenAt").value(hasItem(notNullValue())))
                // The quiet one is still quiet; the join must not spill across hotels.
                .andExpect(jsonPath("$[?(@.hotelId=='quiet-hotel')].deviceCount").value(hasItem(0)));
    }

    /** The listing is the one place a key could leak to a whole page at once. */
    @Test
    void theListingNeverCarriesAnApiKey() throws Exception {
        provision("secretive");

        String body = mvc.perform(get("/v1/admin/hotels").header("Authorization", ADMIN))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        org.junit.jupiter.api.Assertions.assertFalse(
                body.toLowerCase().contains("apikey"), "the listing leaked an api key: " + body);
    }
}
