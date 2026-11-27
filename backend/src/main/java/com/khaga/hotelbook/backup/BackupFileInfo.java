package com.khaga.hotelbook.backup;

/** One stored backup, as the app's BackupFile model expects it. */
public record BackupFileInfo(String id, String name, long sizeBytes, long createdAt) {
}
