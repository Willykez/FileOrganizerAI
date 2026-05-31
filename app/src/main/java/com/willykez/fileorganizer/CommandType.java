package com.willykez.fileorganizer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public enum CommandType {

    UNKNOWN(
            "Unknown", Category.ANALYSIS, "Unknown operation",
            "❓", OperationKind.OTHER, false, Cost.LOW),

    ORGANIZE_BY_TYPE(
            "Organize by File Type", Category.ORGANIZATION,
            "Sort every file into typed sub-folders (Images, Videos, Audio, Documents…)",
            "📂", OperationKind.ORGANIZE, false, Cost.HIGH),

    ORGANIZE_BY_DATE(
            "Organize by Date", Category.ORGANIZATION,
            "Sort files into year/month folders based on last-modified date",
            "📅", OperationKind.ORGANIZE, false, Cost.HIGH),

    ORGANIZE_DOWNLOADS_BY_DATE(
            "Organize Downloads by Date", Category.ORGANIZATION,
            "Sort the Downloads folder into dated sub-folders",
            "📥", OperationKind.ORGANIZE, false, Cost.MEDIUM),

    ORGANIZE_MEDIA_BY_SOURCE(
            "Organize Media by Source", Category.ORGANIZATION,
            "Group media into Camera, WhatsApp, Telegram, Screenshots sub-folders",
            "🖼️", OperationKind.ORGANIZE, false, Cost.HIGH),

    ORGANIZE_CODE_PROJECTS(
            "Organize Code Projects", Category.ORGANIZATION,
            "Move detected code project folders into a unified Projects directory",
            "💻", OperationKind.ORGANIZE, false, Cost.MEDIUM),

    ORGANIZE_SCREEN_RECORDINGS(
            "Organize Screen Recordings", Category.ORGANIZATION,
            "Consolidate all screen recordings into Videos/ScreenRecordings",
            "🎥", OperationKind.ORGANIZE, false, Cost.LOW),

    MOVE_SCREENSHOTS(
            "Move Screenshots", Category.MOVE,
            "Consolidate all screenshots into Organized/Screenshots",
            "📸", OperationKind.MOVE, false, Cost.LOW),

    MOVE_WHATSAPP_IMAGES(
            "Move WhatsApp Images", Category.MOVE,
            "Gather WhatsApp received images into one folder",
            "💬", OperationKind.MOVE, false, Cost.LOW),

    MOVE_WHATSAPP_VIDEOS(
            "Move WhatsApp Videos", Category.MOVE,
            "Gather WhatsApp received videos into one folder",
            "🎬", OperationKind.MOVE, false, Cost.LOW),

    MOVE_TELEGRAM_MEDIA(
            "Move Telegram Media", Category.MOVE,
            "Consolidate Telegram downloads (images, videos, docs) into one folder",
            "✈️", OperationKind.MOVE, false, Cost.MEDIUM),

    MOVE_DOWNLOADS(
            "Move Downloads", Category.MOVE,
            "Move all files from the Downloads folder to Organized/Downloads",
            "📦", OperationKind.MOVE, false, Cost.MEDIUM),

    MOVE_LARGE_FILES(
            "Move Large Files (>50 MB)", Category.MOVE,
            "Move files over 50 MB into Organized/LargeFiles",
            "🐘", OperationKind.MOVE, false, Cost.MEDIUM),

    MOVE_OLD_FILES(
            "Move Old Files (>180 days)", Category.MOVE,
            "Move files unmodified for over 180 days into Organized/OldFiles",
            "🕰️", OperationKind.MOVE, false, Cost.HIGH),

    MOVE_AUDIO(
            "Move Audio Files", Category.MOVE,
            "Collect all audio files into Organized/Audio",
            "🎵", OperationKind.MOVE, false, Cost.MEDIUM),

    MOVE_VIDEOS(
            "Move Videos", Category.MOVE,
            "Collect all video files into Organized/Videos",
            "🎞️", OperationKind.MOVE, false, Cost.MEDIUM),

    MOVE_DOCUMENTS(
            "Move Documents", Category.MOVE,
            "Collect all documents (PDF, Office, text) into Organized/Documents",
            "📄", OperationKind.MOVE, false, Cost.MEDIUM),

    MOVE_IMAGES(
            "Move Images", Category.MOVE,
            "Collect all image files into Organized/Images",
            "🖼️", OperationKind.MOVE, false, Cost.MEDIUM),

    MOVE_MEDIA_TO_SDCARD(
            "Move Media to SD Card", Category.MOVE,
            "Transfer photos and videos from internal storage to the SD card",
            "💾", OperationKind.MOVE, false, Cost.HIGH),

    MOVE_CAMERA_TO_SDCARD(
            "Move Camera Roll to SD Card", Category.MOVE,
            "Transfer DCIM/Camera files to the SD card",
            "📸", OperationKind.MOVE, false, Cost.HIGH),

    OFFLOAD_LARGE_VIDEOS(
            "Offload Large Videos to SD Card", Category.MOVE,
            "Move videos over 500 MB from internal storage to SD card",
            "📽️", OperationKind.MOVE, false, Cost.HIGH),

    MOVE_ARCHIVES_TO_EXTERNAL(
            "Move Archives to External Storage", Category.MOVE,
            "Transfer zip/rar/7z archives to SD card or USB storage",
            "🗜️", OperationKind.MOVE, false, Cost.MEDIUM),

    DELETE_DUPLICATES(
            "Delete Duplicates", Category.CLEANUP,
            "Find and remove duplicate files (verified by SHA-256 hash)",
            "👯", OperationKind.DELETE, false, Cost.HIGH),

    DELETE_EMPTY_FOLDERS(
            "Delete Empty Folders", Category.CLEANUP,
            "Remove all empty directories from storage",
            "🗑️", OperationKind.DELETE, false, Cost.LOW),

    DELETE_CACHE(
            "Delete Cache Files", Category.CLEANUP,
            "Delete .tmp, .cache, and other temporary files",
            "🧹", OperationKind.DELETE, false, Cost.MEDIUM),

    DELETE_APKS(
            "Delete APK Files", Category.CLEANUP,
            "Remove APK installer files from Downloads and other folders",
            "🤖", OperationKind.DELETE, false, Cost.LOW),

    DELETE_THUMBNAILS(
            "Delete Thumbnail Caches", Category.CLEANUP,
            "Clear .thumbnails folders to reclaim space",
            "🖼️", OperationKind.DELETE, false, Cost.LOW),

    DELETE_TEMP_FILES(
            "Delete Temporary Files", Category.CLEANUP,
            "Remove .tmp and .temp files from all storage volumes",
            "⏱️", OperationKind.DELETE, false, Cost.LOW),

    DELETE_CRASH_LOGS(
            "Delete Crash Logs", Category.CLEANUP,
            "Remove crash dump, ANR trace, and logcat files from external storage",
            "🚨", OperationKind.DELETE, false, Cost.LOW),

    DELETE_UNUSED_APKS(
            "Delete Unused APKs", Category.CLEANUP,
            "Remove APKs whose package is already installed on the device",
            "📦", OperationKind.DELETE, false, Cost.MEDIUM),

    CLEAN_WHATSAPP_SENT_JUNK(
            "Clean WhatsApp Sent Folder", Category.SOCIAL,
            "Remove already-sent WhatsApp media that duplicates your originals",
            "📤", OperationKind.DELETE, false, Cost.MEDIUM),

    MOVE_TELEGRAM_MEDIA_ALT(
            "Organize Telegram Downloads", Category.SOCIAL,
            "Sort Telegram media into sub-folders by type (Images, Video, Docs)",
            "✈️", OperationKind.ORGANIZE, false, Cost.MEDIUM),

    CLEAN_TIKTOK_CACHE(
            "Clean TikTok Cache", Category.SOCIAL,
            "Remove TikTok app cache and draft leftovers from Android/data",
            "🎵", OperationKind.DELETE, false, Cost.LOW),

    CLEAN_INSTAGRAM_CACHE(
            "Clean Instagram Cache", Category.SOCIAL,
            "Remove Instagram temporary files and cached reels",
            "📸", OperationKind.DELETE, false, Cost.LOW),

    CLEAN_GRADLE_CACHE(
            "Clean Gradle Cache", Category.DEVELOPER,
            "Remove the Gradle build cache (.gradle folder) from internal storage",
            "🔨", OperationKind.DELETE, false, Cost.MEDIUM),

    REMOVE_NODE_MODULES(
            "Remove node_modules Folders", Category.DEVELOPER,
            "Find and delete all node_modules directories (can be very large)",
            "📦", OperationKind.DELETE, false, Cost.HIGH),

    CLEAN_BUILD_OUTPUTS(
            "Clean Build Output Folders", Category.DEVELOPER,
            "Remove /build, /dist, /out directories inside code project folders",
            "🏗️", OperationKind.DELETE, false, Cost.MEDIUM),

    WIPE_DALVIK_CACHE(
            "Wipe Dalvik/ART Cache", Category.ROOT,
            "Clear /data/dalvik-cache to force ART re-optimization on next boot",
            "⚡", OperationKind.DELETE, true, Cost.MEDIUM),

    CLEAN_SYSTEM_LOGS(
            "Clean System Logs", Category.ROOT,
            "Remove system logcat and bugreport files from /data/log",
            "📝", OperationKind.DELETE, true, Cost.LOW),

    REMOVE_ORPHANED_ANDROID_DATA(
            "Remove Orphaned App Data", Category.ROOT,
            "Delete /data/data entries for packages no longer installed",
            "👻", OperationKind.DELETE, true, Cost.HIGH),

    CLEAR_PACKAGE_CACHE(
            "Clear All Package Caches", Category.ROOT,
            "Wipe the cache directory of every installed application via root",
            "🧹", OperationKind.DELETE, true, Cost.HIGH),

    FIX_STORAGE_PERMISSIONS(
            "Fix Storage Permissions", Category.ROOT,
            "Reset file permissions on /sdcard to standard Android defaults",
            "🔑", OperationKind.OTHER, true, Cost.MEDIUM),

    FIND_LARGEST_FILES(
            "Find Largest Files", Category.ANALYSIS,
            "Identify the top 100 largest files across all active storage",
            "🔍", OperationKind.OTHER, false, Cost.HIGH),

    FIND_UNUSED_FILES(
            "Find Unused Files", Category.ANALYSIS,
            "Identify files not accessed (last-modified) in over a year",
            "🕸️", OperationKind.OTHER, false, Cost.HIGH),

    ANALYZE_STORAGE_USAGE(
            "Analyze Storage Usage", Category.ANALYSIS,
            "Generate a breakdown of storage consumption by file type and folder",
            "📊", OperationKind.OTHER, false, Cost.HIGH),

    AUTO_ORGANIZE_DAILY(
            "Daily Auto-Organize", Category.AUTOMATION,
            "Schedule automatic nightly organization of Downloads and Screenshots",
            "🤖", OperationKind.ORGANIZE, false, Cost.HIGH),

    NIGHTLY_CLEANUP(
            "Nightly Cleanup", Category.AUTOMATION,
            "Schedule automatic deletion of temp files and empty folders each night",
            "🌙", OperationKind.DELETE, false, Cost.MEDIUM);

    public final String displayName;
    public final Category category;
    public final String description;
    public final String emoji;
    public final OperationKind kind;
    public final boolean requiresRoot;
    public final Cost estimatedCost;

    CommandType(String displayName, Category category, String description,
                String emoji, OperationKind kind, boolean requiresRoot, Cost estimatedCost) {
        this.displayName = displayName;
        this.category = category;
        this.description = description;
        this.emoji = emoji;
        this.kind = kind;
        this.requiresRoot = requiresRoot;
        this.estimatedCost = estimatedCost;
    }

    public enum OperationKind {
        MOVE, DELETE, ORGANIZE, OTHER
    }

    public enum Category {
        ORGANIZATION("Organize"),
        MOVE("Move & Relocate"),
        CLEANUP("Clean Up"),
        SOCIAL("Social Media"),
        DEVELOPER("Developer Tools"),
        ROOT("Root Operations"),
        ANALYSIS("Storage Analysis"),
        AUTOMATION("Automation");

        public final String label;
        Category(String label) { this.label = label; }
    }

    public enum Cost { LOW, MEDIUM, HIGH }

    public static List<CommandType> byCategory(Category category) {
        List<CommandType> result = new ArrayList<>();
        for (CommandType cmd : values()) {
            if (cmd.category == category) result.add(cmd);
        }
        return Collections.unmodifiableList(result);
    }

    public static List<CommandType> nonRootCommands() {
        List<CommandType> result = new ArrayList<>();
        for (CommandType cmd : values()) {
            if (!cmd.requiresRoot) result.add(cmd);
        }
        return Collections.unmodifiableList(result);
    }

    public static List<CommandType> rootOnlyCommands() {
        return byCategory(Category.ROOT);
    }
}