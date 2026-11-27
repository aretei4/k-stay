package com.khaga.hotelbook;

import io.github.cdimascio.dotenv.Dotenv;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Licence and backup endpoints for the K-Stay hotel app.
 *
 * Two jobs, and deliberately nothing else:
 *   - tell an install what it is allowed to do (NFR-10)
 *   - hold its encrypted backups (NFR-13)
 *
 * The backups arrive already AES-GCM encrypted by the phone, so this service
 * never sees a guest name. Keep it that way: no decryption belongs here.
 */
@SpringBootApplication
public class HotelbookBackendApplication {

    public static void main(String[] args) {
        // .env beside the jar, if there is one. A missing file is not an error.
        //
        // Blank entries are skipped rather than applied. dotenv's own
        // systemProperties() would set DB_URL="" for a bare `DB_URL=`, and an
        // empty property is not an absent one: Spring would stop falling back
        // to the H2 file and quietly start an in-memory database instead,
        // losing every hotel's key on restart.
        //
        // A real environment variable always wins, so a container's settings
        // override the file rather than the other way round.
    	System.setProperty("user.timezone", "Asia/Kolkata");
        Dotenv.configure()
                .ignoreIfMissing()
                .ignoreIfMalformed()
                .load()
                .entries()
                .forEach(entry -> {
                    if (!entry.getValue().isBlank()
                            && System.getenv(entry.getKey()) == null
                            && System.getProperty(entry.getKey()) == null) {
                        System.setProperty(entry.getKey(), entry.getValue());
                    }
                });

        reportConfiguration();

        SpringApplication.run(HotelbookBackendApplication.class, args);
    }

    /**
     * Says, at startup, where the settings came from.
     *
     * dotenv reads `.env` from the process working directory and
     * `ignoreIfMissing()` means a service started from anywhere else simply
     * gets nothing, with no error. The symptoms are then baffling: every
     * administration call answers 401 because the admin key is unset, and the
     * database quietly becomes an H2 file under whatever directory the service
     * happened to start in.
     *
     * Names and presence only. A value is never logged.
     */
    private static void reportConfiguration() {
        Logger log = LoggerFactory.getLogger(HotelbookBackendApplication.class);
        Path working = Path.of("").toAbsolutePath();
        Path envFile = working.resolve(".env");

        log.info("working directory: {}", working);
        if (Files.exists(envFile)) {
            log.info("read settings from {}", envFile);
        } else {
            log.warn("no .env at {} -- settings must come from the environment", envFile);
        }

        for (String key : new String[] {
                "DB_URL", "DB_USER", "DB_PASSWORD",
                "ADMIN_API_KEY", "SERVER_CONTEXT_PATH",
                "BACKUP_STORAGE_DIR", "BACKUP_KEEP_PER_HOTEL",
        }) {
            log.info("  {}: {}", key, configured(key) ? "set" : "not set");
        }

        if (!configured("ADMIN_API_KEY")) {
            log.warn("ADMIN_API_KEY is not set: /v1/admin/** will answer 401 to every "
                    + "request, including yours. No licence can be issued or changed.");
        }
        if (!configured("DB_URL")) {
            log.warn("DB_URL is not set: falling back to an H2 file under ./data, "
                    + "relative to the working directory above. Start the service "
                    + "somewhere else and it will appear to have lost every hotel.");
        }
    }

    private static boolean configured(String key) {
        String value = System.getProperty(key);
        if (value == null) {
            value = System.getenv(key);
        }
        return value != null && !value.isBlank();
    }
}
