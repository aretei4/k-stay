package com.khaga.hotelbook.backup;

import com.khaga.hotelbook.security.ApiKeys;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * A hotel's encrypted backups (NFR-13). Mirrors what the app's
 * {@code BackupDataSource} needs: upload, list, download, delete.
 *
 * The hotel is taken from the bearer key by {@code ApiKeys.HotelKeyInterceptor},
 * never from a parameter, so there is no id to tamper with.
 */
@RestController
@RequestMapping("/v1/backups")
public class BackupController {

    private final BackupService backups;

    public BackupController(BackupService backups) {
        this.backups = backups;
    }

    private static String hotelId(HttpServletRequest request) {
        return (String) request.getAttribute(ApiKeys.HOTEL_ID_ATTRIBUTE);
    }

    @GetMapping
    public List<BackupFileInfo> list(HttpServletRequest request) {
        return backups.list(hotelId(request));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BackupFileInfo> upload(
            HttpServletRequest request,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "name", required = false) String name) throws IOException {

        if (file.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        // A suspended hotel keeps read access to what it already has, but stops
        // adding: storage is the part that costs money.
        if ("DISABLED".equals(request.getAttribute("hotelbook.access"))) {
            return ResponseEntity.status(403).build();
        }
        return ResponseEntity.ok(backups.store(hotelId(request), file, name));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Resource> download(HttpServletRequest request, @PathVariable String id) {
        String hotelId = hotelId(request);
        var path = backups.contents(hotelId, id);
        if (path.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        String name = backups.info(hotelId, id).map(BackupFileInfo::name).orElse("backup.zip");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new FileSystemResource(path.get()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(HttpServletRequest request, @PathVariable String id) {
        return backups.delete(hotelId(request), id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }
}
