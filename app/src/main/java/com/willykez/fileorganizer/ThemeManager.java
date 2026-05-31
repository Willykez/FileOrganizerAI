package com.willykez.fileorganizer;

import android.content.Context;
import android.content.res.Configuration;

/**
 * Single source of truth for all colors and typography.
 * Detects dark/light mode and exposes semantic color tokens.
 * Query once in Activity.onCreate() and pass around by reference.
 */
public class ThemeManager {

    // ── Typography scale (sp) ────────────────────────────────────────────────
    public static final int TEXT_TITLE   = 20;  // Screen titles, hero numbers
    public static final int TEXT_HEADER  = 16;  // Card headers, section labels
    public static final int TEXT_BODY    = 14;  // Primary content
    public static final int TEXT_CAPTION = 12;  // Subtitles, badges, tags

    // ── Mode ─────────────────────────────────────────────────────────────────
    public final boolean isDark;

    // ── Background tiers ─────────────────────────────────────────────────────
    public final int bg;        // Page background
    public final int surface;   // Card surface
    public final int surface2;  // Slightly elevated surface (sheet handle bar, etc.)
    public final int stroke;    // Card borders
    public final int divider;   // Thin horizontal rules

    // ── Brand ────────────────────────────────────────────────────────────────
    public final int primary;       // Primary action color
    public final int primaryDark;   // Pressed / darker variant
    public final int primaryLight;  // Tint for backgrounds, chips

    // ── Text ─────────────────────────────────────────────────────────────────
    public final int text1;   // Primary text
    public final int text2;   // Secondary text
    public final int hint;    // Placeholder / disabled text

    // ── Semantic ─────────────────────────────────────────────────────────────
    public final int success;
    public final int error;
    public final int warning;

    // ── Component tokens ─────────────────────────────────────────────────────
    public final int chipBg;
    public final int chipText;
    public final int chipOutline;   // for secondary (outline) chips

    public final int badgeBg;
    public final int badgeText;

    public final int cartBarBg;
    public final int cartBarText;
    public final int cartBarDisabled;

    public final int skeletonBase;  // Shimmer base color
    public final int overlay;       // Dim scrim behind sheets

    // ── Log colors ───────────────────────────────────────────────────────────
    public final int logSuccess;
    public final int logSuccessBg;
    public final int logError;
    public final int logErrorBg;

    // ── Constructor ───────────────────────────────────────────────────────────

    public ThemeManager(Context ctx) {
        int uiMode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        isDark = uiMode == Configuration.UI_MODE_NIGHT_YES;

        if (isDark) {
            bg        = 0xFF0E1512;
            surface   = 0xFF1A2420;
            surface2  = 0xFF232D28;
            stroke    = 0xFF2E3D35;
            divider   = 0xFF1E2C24;

            primary      = 0xFF56BC6A;
            primaryDark  = 0xFF3D9150;
            primaryLight = 0xFF1B3D22;

            text1 = 0xFFE8F5E9;
            text2 = 0xFF81A882;
            hint  = 0xFF4A6450;

            chipBg      = 0xFF1B3D22;
            chipText    = 0xFF81C784;
            chipOutline = 0xFF3D7D4A;

            badgeBg   = 0xFF1B3D22;
            badgeText = 0xFF81C784;

            cartBarBg       = 0xFF2E7D32;
            cartBarText     = 0xFFFFFFFF;
            cartBarDisabled = 0xFF2A3A2D;

            skeletonBase = 0xFF2A332E;
            overlay      = 0xCC000000;

            logSuccess   = 0xFF81C784;
            logSuccessBg = 0xFF0D2010;
            logError     = 0xFFEF9A9A;
            logErrorBg   = 0xFF2D0A0A;
        } else {
            bg        = 0xFFF0F5F1;
            surface   = 0xFFFFFFFF;
            surface2  = 0xFFF7FAF8;
            stroke    = 0xFFCCDDD0;
            divider   = 0xFFDEEBE1;

            primary      = 0xFF1B6E38;
            primaryDark  = 0xFF0D4A24;
            primaryLight = 0xFFD0EDD8;

            text1 = 0xFF1A1A1A;
            text2 = 0xFF5C6B5E;
            hint  = 0xFF9EB3A4;

            chipBg      = 0xFFD4EDD9;
            chipText    = 0xFF1B6E38;
            chipOutline = 0xFF1B6E38;

            badgeBg   = 0xFFE8F5EC;
            badgeText = 0xFF1B6E38;

            cartBarBg       = 0xFF1B6E38;
            cartBarText     = 0xFFFFFFFF;
            cartBarDisabled = 0xFFB0C4B5;

            skeletonBase = 0xFFE0EAE3;
            overlay      = 0x88000000;

            logSuccess   = 0xFF1B5E20;
            logSuccessBg = 0xFFEDF7EE;
            logError     = 0xFFB71C1C;
            logErrorBg   = 0xFFFDECEC;
        }

        success = isDark ? 0xFF66BB6A : 0xFF1B5E20;
        error   = isDark ? 0xFFEF5350 : 0xFFB71C1C;
        warning = isDark ? 0xFFFFB74D : 0xFFE65100;
    }
}
