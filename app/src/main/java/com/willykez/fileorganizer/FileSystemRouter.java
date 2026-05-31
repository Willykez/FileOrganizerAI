package com.willykez.fileorganizer;

import android.os.Environment;
import java.io.*;
import java.util.Locale;

/**
 * Abstracts all destructive file-system operations behind a safety layer.
 *
 * Key principle: Nothing is ever hard-deleted immediately.
 *   • {@link #trash(File)} moves files to {@code Organized/.trash/} with a timestamp suffix,
 *     returning the destination path so the UndoLedger can record a restore op.
 *   • {@link #restore(String, String)} reverses a trash op.
 *   • {@link #purgeExpiredTrash(int)} deletes trash items older than N days
 *     (called by WorkManager once per day, never at launch).
 *
 * For standard (internal storage) moves, delegates to {@link AppUtil#moveFile}.
 * SD-card / SAF support can be added by implementing the {@link StorageAdapter} interface.
 */
public class FileSystemRouter {

    private static final String TRASH_FOLDER = "Organized" + File.separator + ".trash";

    private final File trashDir;

    public FileSystemRouter() {
        File sdCard = Environment.getExternalStorageDirectory();
        trashDir = new File(sdCard, TRASH_FOLDER);
        AppUtil.ensureDir(trashDir);
    }

    // ── Soft delete ───────────────────────────────────────────────────────────

    /**
     * Moves {@code file} to the in-app recycle bin.
     * @return The trash destination path (needed for undo), or null if the move failed.
     */
    public String trash(File file) {
        if (!file.exists()) return null;
        // Suffix with original-path-encoded timestamp so restore can find it uniquely
        String trashName = System.currentTimeMillis() + "__" + file.getName();
        File dest = new File(trashDir, trashName);
        return AppUtil.moveFile(file, dest) ? dest.getAbsolutePath() : null;
    }

    /**
     * Restores a trashed file back to its original location.
     * @param trashPath    Path inside .trash/ as returned by {@link #trash}.
     * @param originalPath Destination to restore to.
     */
    public boolean restore(String trashPath, String originalPath) {
        File src = new File(trashPath);
        File dst = new File(originalPath);
        AppUtil.ensureDir(dst.getParentFile());
        return AppUtil.moveFile(src, dst);
    }

    // ── Standard moves (routed through safety checks) ─────────────────────────

    /**
     * Safely moves {@code src} to {@code dst}, resolving name conflicts automatically.
     * @return true on success.
     */
    public boolean move(File src, File dst) {
        if (!src.exists()) return false;
        File safeDst = AppUtil.resolveConflict(dst);
        AppUtil.ensureDir(safeDst.getParentFile());
        return AppUtil.moveFile(src, safeDst);
    }

    // ── Trash management ─────────────────────────────────────────────────────

    /**
     * Hard-deletes trash items older than {@code days} days.
     * Safe to call on a background thread. Should be called by WorkManager, not at launch.
     * @return Bytes permanently freed.
     */
    public long purgeExpiredTrash(int days) {
        long cutoff = System.currentTimeMillis() - (long) days * 24 * 60 * 60 * 1000;
        long freed = 0;
        File[] items = trashDir.listFiles();
        if (items == null) return 0;
        for (File item : items) {
            if (item.lastModified() < cutoff) {
                freed += item.length();
                item.delete();
            }
        }
        return freed;
    }

    /** Total size of files currently in the trash. */
    public long trashSize() {
        long total = 0;
        File[] items = trashDir.listFiles();
        if (items != null) for (File f : items) total += f.length();
        return total;
    }

    public int trashCount() {
        File[] items = trashDir.listFiles();
        return items != null ? items.length : 0;
    }

    public File getTrashDir() { return trashDir; }

    // ── StorageAdapter interface (extensibility hook) ─────────────────────────

    /**
     * Implement to support alternative storage backends (e.g., SD card via SAF DocumentFile).
     * Not yet wired up in this version; prepared for Android 11+ SD-card support.
     */
    public interface StorageAdapter {
        boolean canHandle(File file);
        boolean move(File src, File dst);
        boolean delete(File file);
    }
}
