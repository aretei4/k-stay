package com.khaga.hotelbook.backup;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores a hotel's encrypted backup zips: bytes on disk, metadata in the database.
 *
 * The file arrives already AES-GCM encrypted by the phone, and the key never
 * leaves it, so what sits on this disk is opaque to us. The stored filename is a
 * generated id rather than anything the client sent — a client-supplied name is
 * a path-traversal waiting to happen.
 */
@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);

    private static final RowMapper<BackupFileInfo> MAPPER = (rs, n) -> new BackupFileInfo(
            rs.getString("id"),
            rs.getString("name"),
            rs.getLong("size_bytes"),
            rs.getLong("created_at"));

    private final JdbcTemplate jdbc;
    private final Path storageDir;
    private final int keepPerHotel;

    public BackupService(
            JdbcTemplate jdbc,
            @Value("${backup.storage-dir:./data/backups}") String storageDir,
            @Value("${backup.keep-per-hotel:7}") int keepPerHotel) {
        this.jdbc = jdbc;
        this.storageDir = Path.of(storageDir).toAbsolutePath().normalize();
        this.keepPerHotel = keepPerHotel;
    }

    public List<BackupFileInfo> list(String hotelId) {
        return jdbc.query(
                "SELECT * FROM backup_file WHERE hotel_id = ? ORDER BY created_at DESC", MAPPER, hotelId);
    }

    public BackupFileInfo store(String hotelId, MultipartFile file, String name) throws IOException {
        String id = UUID.randomUUID().toString();
        Path dir = hotelDir(hotelId);
        Files.createDirectories(dir);

        try (InputStream in = file.getInputStream()) {
            Files.copy(in, dir.resolve(id), StandardCopyOption.REPLACE_EXISTING);
        }

        long now = System.currentTimeMillis();
        String safeName = sanitise(name == null || name.isBlank() ? file.getOriginalFilename() : name);
        jdbc.update(
                "INSERT INTO backup_file (id, hotel_id, name, size_bytes, created_at) VALUES (?, ?, ?, ?, ?)",
                id, hotelId, safeName, file.getSize(), now);

        prune(hotelId);
        return new BackupFileInfo(id, safeName, file.getSize(), now);
    }

    public Optional<Path> contents(String hotelId, String id) {
        Integer owned = jdbc.queryForObject(
                "SELECT COUNT(*) FROM backup_file WHERE id = ? AND hotel_id = ?", Integer.class, id, hotelId);
        if (owned == null || owned == 0) {
            return Optional.empty();
        }
        Path path = hotelDir(hotelId).resolve(id);
        return Files.isRegularFile(path) ? Optional.of(path) : Optional.empty();
    }

    public Optional<BackupFileInfo> info(String hotelId, String id) {
        return jdbc.query("SELECT * FROM backup_file WHERE id = ? AND hotel_id = ?", MAPPER, id, hotelId)
                .stream().findFirst();
    }

    public boolean delete(String hotelId, String id) {
        int rows = jdbc.update("DELETE FROM backup_file WHERE id = ? AND hotel_id = ?", id, hotelId);
        if (rows == 0) {
            return false;
        }
        try {
            Files.deleteIfExists(hotelDir(hotelId).resolve(id));
        } catch (IOException e) {
            // The row is gone, so the file is unreachable; log and move on rather
            // than failing a delete the caller has every right to expect.
            log.warn("could not remove backup file {} for hotel {}", id, hotelId, e);
        }
        return true;
    }

    /** Keeps the newest {@code keep-per-hotel}; the phone does the same with Drive. */
    private void prune(String hotelId) {
        List<BackupFileInfo> existing = list(hotelId);
        for (int i = keepPerHotel; i < existing.size(); i++) {
            delete(hotelId, existing.get(i).id());
        }
    }

    private Path hotelDir(String hotelId) {
        Path dir = storageDir.resolve(sanitise(hotelId)).normalize();
        if (!dir.startsWith(storageDir)) {
            throw new IllegalArgumentException("hotel id escapes the storage directory");
        }
        return dir;
    }

    /** Only what we are willing to put in a path or a Content-Disposition header. */
    private static String sanitise(String value) {
        if (value == null || value.isBlank()) {
            return "unnamed";
        }
        String cleaned = value.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.length() > 120 ? cleaned.substring(0, 120) : cleaned;
    }
}
