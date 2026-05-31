package com.willykez.fileorganizer;

import android.content.Context;
import android.os.Environment;
import android.os.StatFs;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.*;
import java.lang.reflect.Type;
import java.util.*;

/**
 * Handles storage scanning, metadata persistence, and device storage statistics.
 * Merges the former StorageScanner + MetadataManager classes.
 */
public class StorageManager {

    private static final String METADATA_FILE = "file_metadata.json";
    private final Context context;
    private final Gson gson;

    public StorageManager(Context context) {
        this.context = context;
        this.gson = FileOrganizerApp.gson;
    }

    // ── Scanning ────────────────────────────────────────────────────────────

    /**
     * Scans primary external storage and any removable SD card volumes.
     * @param callback Receives progress updates on the calling thread.
     */
    public List<FileModel> scanAll(ScanCallback callback) {
        List<FileModel> result = new ArrayList<>();

        File primary = Environment.getExternalStorageDirectory();
        if (primary != null && primary.exists()) {
            scanDir(primary, result, callback);
        }

        // Additional volumes (SD card, USB OTG, etc.)
        File[] extras = context.getExternalFilesDirs(null);
        if (extras != null) {
            for (File dir : extras) {
                if (dir == null) continue;
                // Navigate from Android/data/<pkg>/ up to the storage root
                File root = dir;
                for (int i = 0; i < 4 && root.getParentFile() != null; i++) {
                    root = root.getParentFile();
                }
                if (root.exists() && !root.equals(primary)) {
                    scanDir(root, result, callback);
                }
            }
        }
        return result;
    }

    private void scanDir(File dir, List<FileModel> sink, ScanCallback cb) {
        if (!dir.exists() || !dir.canRead()) return;
        File[] children = dir.listFiles();
        if (children == null) return;

        for (File child : children) {
            FileModel m = new FileModel();
            m.absolutePath = child.getAbsolutePath();
            m.name         = child.getName();
            m.parentPath   = child.getParent();
            m.isDirectory  = child.isDirectory();
            m.lastModified = child.lastModified();
            m.sizeBytes    = child.isFile() ? child.length() : 0L;
            m.extension    = FileModel.extensionOf(m.name);
            FileModel.classify(m);
            sink.add(m);

            if (cb != null) cb.onProgress(sink.size(), m.name);

            if (child.isDirectory() && !isExcluded(m.name)) {
                scanDir(child, sink, cb);
            }
        }
    }

    private static boolean isExcluded(String name) {
        if (name == null) return true;
        String lo = name.toLowerCase(Locale.ROOT);
        return lo.equals("android") || lo.equals("lost.dir") || lo.startsWith(".");
    }

    // ── Storage statistics ───────────────────────────────────────────────────

    public static StorageStats getDeviceStats() {
        try {
            File root = Environment.getExternalStorageDirectory();
            StatFs stat = new StatFs(root != null ? root.getPath() : "/sdcard");
            long total = stat.getTotalBytes();
            long free  = stat.getAvailableBytes();
            return new StorageStats(total, total - free, free);
        } catch (Exception e) {
            return new StorageStats(0, 0, 0);
        }
    }

    public static class StorageStats {
        public final long totalBytes;
        public final long usedBytes;
        public final long freeBytes;
        /** 0.0 – 1.0 fraction of storage used. */
        public final float usedFraction;

        StorageStats(long total, long used, long free) {
            this.totalBytes   = total;
            this.usedBytes    = used;
            this.freeBytes    = free;
            this.usedFraction = total > 0 ? (float) used / total : 0f;
        }

        public String usedLabel()  { return AppUtil.formatSize(usedBytes);  }
        public String freeLabel()  { return AppUtil.formatSize(freeBytes);  }
        public String totalLabel() { return AppUtil.formatSize(totalBytes); }
        public int usedPercent()   { return Math.round(usedFraction * 100); }
    }

    // ── Metadata persistence ─────────────────────────────────────────────────

    public void save(List<FileModel> files) {
        try (FileOutputStream fos = context.openFileOutput(METADATA_FILE, Context.MODE_PRIVATE);
             OutputStreamWriter writer = new OutputStreamWriter(fos)) {
            gson.toJson(files, writer);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public List<FileModel> load() {
        File file = new File(context.getFilesDir(), METADATA_FILE);
        if (!file.exists()) return new ArrayList<>();
        try (FileInputStream fis = context.openFileInput(METADATA_FILE);
             InputStreamReader reader = new InputStreamReader(fis)) {
            Type type = new TypeToken<List<FileModel>>() {}.getType();
            List<FileModel> result = gson.fromJson(reader, type);
            return result != null ? result : new ArrayList<>();
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    public boolean hasMetadata() {
        return new File(context.getFilesDir(), METADATA_FILE).exists();
    }

    // ── Callback interface ───────────────────────────────────────────────────

    public interface ScanCallback {
        /** Called for every file/directory discovered. Runs on the background thread. */
        void onProgress(int totalFound, String currentFileName);
    }
}
