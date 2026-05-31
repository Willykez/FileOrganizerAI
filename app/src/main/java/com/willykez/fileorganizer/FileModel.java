package com.willykez.fileorganizer;

import java.io.File;
import java.util.Locale;

/**
 * A single file/folder entry with full metadata and classification.
 * Merges the former FileMetadata + FileCategoryDetector classes.
 */
public class FileModel {

    // ── Fields ─────────────────────────────────────────────────────────────

    public String absolutePath;
    public String name;
    public String parentPath;
    public boolean isDirectory;
    public long sizeBytes;
    public long lastModified;
    public String extension;
    public String mimeType;
    public String category;    // IMAGE | VIDEO | AUDIO | DOCUMENT | APK | ARCHIVE | CODE | TEMP | FOLDER | OTHER
    public String subCategory; // SCREENSHOT | CAMERA | WHATSAPP_IMAGE | WHATSAPP_VIDEO | TELEGRAM | DOWNLOAD | ...
    public String hash;        // SHA-256 hash – computed lazily for duplicate detection

    // ── Classification (static helpers) ────────────────────────────────────

    /** Fills mimeType, category, and subCategory in-place. */
    public static void classify(FileModel m) {
        m.mimeType    = mimeFor(m.extension);
        m.category    = categoryFor(m);
        m.subCategory = subCategoryFor(m);
    }

    public static String mimeFor(String ext) {
        if (ext == null) return "application/octet-stream";
        switch (ext) {
            case "jpg": case "jpeg": return "image/jpeg";
            case "png":  return "image/png";
            case "gif":  return "image/gif";
            case "webp": return "image/webp";
            case "mp4":  return "video/mp4";
            case "mkv":  return "video/x-matroska";
            case "mp3":  return "audio/mpeg";
            case "wav":  return "audio/wav";
            case "aac":  return "audio/aac";
            case "pdf":  return "application/pdf";
            case "apk":  return "application/vnd.android.package-archive";
            case "zip":  return "application/zip";
            default:     return "application/octet-stream";
        }
    }

    public static String categoryFor(FileModel m) {
        if (m.isDirectory) return "FOLDER";
        String e = m.extension == null ? "" : m.extension;
        switch (e) {
            // Images
            case "jpg": case "jpeg": case "png": case "gif":
            case "bmp": case "webp": case "heic": case "tiff": case "svg":
                return "IMAGE";
            // Videos
            case "mp4": case "mkv": case "avi": case "mov":
            case "flv": case "wmv": case "3gp": case "ts": case "webm":
                return "VIDEO";
            // Audio
            case "mp3": case "wav": case "aac": case "flac":
            case "ogg": case "wma": case "m4a": case "opus":
                return "AUDIO";
            // Documents
            case "pdf": case "doc": case "docx": case "xls": case "xlsx":
            case "ppt": case "pptx": case "txt": case "csv": case "odt":
                return "DOCUMENT";
            // Installers
            case "apk":
                return "APK";
            // Archives
            case "zip": case "rar": case "7z": case "tar": case "gz": case "bz2":
                return "ARCHIVE";
            // Code
            case "java": case "kt": case "py": case "js": case "ts":
            case "html": case "css": case "xml": case "gradle": case "json":
            case "c": case "cpp": case "h": case "swift": case "go": case "rs":
                return "CODE";
            // Temporary / junk
            case "tmp": case "temp": case "log": case "cache":
                return "TEMP";
            default:
                return "OTHER";
        }
    }

    public static String subCategoryFor(FileModel m) {
        String name   = m.name   != null ? m.name.toLowerCase(Locale.ROOT)   : "";
        String parent = m.parentPath != null ? m.parentPath.toLowerCase(Locale.ROOT) : "";

        // Screenshots – by name prefix or parent folder
        if (name.startsWith("screenshot") || parent.endsWith("/screenshots") || parent.contains("/screenshots/"))
            return "SCREENSHOT";
        // Screen recordings
        if (name.startsWith("screen_record") || name.startsWith("screenrecord"))
            return "SCREEN_RECORDING";
        // Camera roll
        if (parent.contains("dcim/camera"))
            return "CAMERA";
        // WhatsApp sub-types
        if (parent.contains("whatsapp/media/whatsapp images"))  return "WHATSAPP_IMAGE";
        if (parent.contains("whatsapp/media/whatsapp video"))   return "WHATSAPP_VIDEO";
        if (parent.contains("whatsapp/media/whatsapp documents")) return "WHATSAPP_DOC";
        if (parent.contains("whatsapp/media/whatsapp audio"))   return "WHATSAPP_AUDIO";
        if (parent.contains("whatsapp/media/sent"))             return "WHATSAPP_SENT";
        if (parent.contains("whatsapp"))                        return "WHATSAPP";
        // Telegram
        if (parent.contains("telegram"))                        return "TELEGRAM";
        // Downloads
        if (parent.contains("/download"))                       return "DOWNLOAD";

        // Code project directories
        if (m.isDirectory) {
            File dir = new File(m.absolutePath);
            if (new File(dir, "build.gradle").exists()
                    || new File(dir, "package.json").exists()
                    || new File(dir, "pom.xml").exists()
                    || new File(dir, ".git").exists()) {
                return "CODE_PROJECT";
            }
        }
        return null;
    }

    // ── Convenience ────────────────────────────────────────────────────────

    /** Returns the extension of {@code name}, lower-cased, or "". */
    public static String extensionOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
