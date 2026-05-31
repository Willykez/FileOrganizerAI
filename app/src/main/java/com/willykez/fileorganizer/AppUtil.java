package com.willykez.fileorganizer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Static utility methods shared across the app.
 * Consolidates FileUtil (IO only) + PermissionsHelper + formatting helpers.
 */
public final class AppUtil {

    private AppUtil() {}

    // ── Formatting ──────────────────────────────────────────────────────────

    public static String formatSize(long bytes) {
        if (bytes < 1_024L)             return bytes + " B";
        if (bytes < 1_024L * 1_024)     return String.format(Locale.US, "%.1f KB", bytes / 1_024.0);
        if (bytes < 1_024L * 1_024 * 1_024)
                                         return String.format(Locale.US, "%.1f MB", bytes / (1_024.0 * 1_024));
        return String.format(Locale.US, "%.2f GB", bytes / (1_024.0 * 1_024 * 1_024));
    }

    public static String formatCount(int count) {
        if (count >= 1_000_000) return String.format(Locale.US, "%.1fM", count / 1_000_000.0);
        if (count >= 1_000)     return String.format(Locale.US, "%.1fK", count / 1_000.0);
        return String.valueOf(count);
    }

    // ── Permissions ─────────────────────────────────────────────────────────

    public static void requestManageStorage(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + activity.getPackageName()));
                activity.startActivityForResult(intent, 101);
            }
        }
    }

    public static boolean hasFullStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return true; // Pre-R relies on READ/WRITE permissions granted at launch
    }

    // ── File I/O ────────────────────────────────────────────────────────────

    public static boolean exists(String path) {
        return path != null && new File(path).exists();
    }

    public static void ensureDir(File dir) {
        if (dir != null && !dir.exists()) dir.mkdirs();
    }

    /**
     * Moves a file, falling back to copy+delete if rename() crosses filesystems.
     * Returns true on success.
     */
    public static boolean moveFile(File src, File dst) {
        if (!src.exists()) return false;
        ensureDir(dst.getParentFile());
        if (src.renameTo(dst)) return true;
        // Cross-filesystem fallback
        try {
            copyStream(src, dst);
            return src.delete();
        } catch (IOException e) {
            dst.delete(); // partial copy cleanup
            return false;
        }
    }

    /** Resolve name conflicts: if dst already exists, append _1, _2, … */
    public static File resolveConflict(File dst) {
        if (!dst.exists()) return dst;
        String name = dst.getName();
        String base = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
        String ext  = name.contains(".") ? name.substring(name.lastIndexOf('.'))   : "";
        File parent = dst.getParentFile();
        for (int i = 1; i < 10_000; i++) {
            File candidate = new File(parent, base + "_" + i + ext);
            if (!candidate.exists()) return candidate;
        }
        return dst; // give up
    }

    /** Recursively deletes a file or directory. */
    public static void delete(File file) {
        if (!file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File c : children) delete(c);
        }
        file.delete();
    }

    /** Deletes a directory only if it is empty. Returns true if deleted. */
    public static boolean deleteIfEmpty(File dir) {
        if (!dir.isDirectory()) return false;
        File[] children = dir.listFiles();
        return (children == null || children.length == 0) && dir.delete();
    }

    /** Recursively removes all empty directories under root (bottom-up). */
    public static int deleteEmptyDirs(File root) {
        if (!root.isDirectory()) return 0;
        int removed = 0;
        File[] children = root.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) removed += deleteEmptyDirs(child);
            }
        }
        // Re-check after recursion
        File[] remaining = root.listFiles();
        if (remaining == null || remaining.length == 0) {
            if (root.delete()) removed++;
        }
        return removed;
    }

    // ── Hashing ─────────────────────────────────────────────────────────────

    /**
     * Computes the SHA-256 hex digest of a file.
     * Returns null if the file cannot be read or hashing fails.
     */
    public static String sha256(File file) {
        if (!file.isFile()) return null;
        try (InputStream in = new BufferedInputStream(new FileInputStream(file), 65_536)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65_536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    // ── Network ──────────────────────────────────────────────────────────────

    @SuppressWarnings("deprecation")
    public static boolean isConnected(Context ctx) {
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        NetworkInfo ni = cm.getActiveNetworkInfo();
        return ni != null && ni.isConnected();
    }

    // ── Internal helpers ─────────────────────────────────────────────────────

    private static void copyStream(File src, File dst) throws IOException {
        try (InputStream  in  = new BufferedInputStream(new FileInputStream(src),  65_536);
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dst), 65_536)) {
            byte[] buf = new byte[65_536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }
}
