package com.willykez.fileorganizer;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import com.google.android.material.card.MaterialCardView;

/**
 * Component factory — single source of truth for all UI element creation.
 * Enforces the design system: 3 button variants, 4 text styles, unified cards.
 */
public class UIFactory {

    // ── Button styles ────────────────────────────────────────────────────────
    public enum ButtonStyle {
        /** Filled green pill — primary CTA (cart bar, confirm). */
        PRIMARY,
        /** Outlined pill — secondary actions (quick actions, suggestion chips). */
        SECONDARY,
        /** No background — ghost links (Select All, Undo). */
        GHOST
    }

    // ── Layout helpers ───────────────────────────────────────────────────────
    public static final int MATCH  = ViewGroup.LayoutParams.MATCH_PARENT;
    public static final int WRAP   = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Context ctx;
    public  final ThemeManager theme;

    public UIFactory(Context ctx, ThemeManager theme) {
        this.ctx   = ctx;
        this.theme = theme;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Typography
    // ════════════════════════════════════════════════════════════════════════

    public TextView text(int sizeSp, String content, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(content);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        return tv;
    }

    public TextView title(String content)   { return bold(ThemeManager.TEXT_TITLE,   content, theme.text1); }
    public TextView header(String content)  { return bold(ThemeManager.TEXT_HEADER,  content, theme.text1); }
    public TextView body(String content)    { return text(ThemeManager.TEXT_BODY,    content, theme.text1); }
    public TextView caption(String content) { return text(ThemeManager.TEXT_CAPTION, content, theme.text2); }

    private TextView bold(int sp, String content, int color) {
        TextView tv = text(sp, content, color);
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Buttons
    // ════════════════════════════════════════════════════════════════════════

    public TextView button(ButtonStyle style, String text, Runnable onClick) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(ThemeManager.TEXT_BODY);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(20), dp(12), dp(20), dp(12));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(v -> onClick.run());

        switch (style) {
            case PRIMARY:
                btn.setTypeface(null, Typeface.BOLD);
                btn.setTextColor(theme.cartBarText);
                btn.setBackground(pill(theme.cartBarBg, dp(28)));
                break;
            case SECONDARY:
                btn.setTextColor(theme.chipOutline);
                GradientDrawable secBg = pill(Color.TRANSPARENT, dp(28));
                secBg.setStroke(dp(1), theme.chipOutline);
                btn.setBackground(secBg);
                break;
            case GHOST:
                btn.setTextColor(theme.primary);
                btn.setPadding(dp(4), dp(8), dp(8), dp(8));
                break;
        }
        return btn;
    }

    /** Primary button spanning full width. */
    public TextView wideButton(String text, Runnable onClick) {
        TextView btn = button(ButtonStyle.PRIMARY, text, onClick);
        btn.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        return btn;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Chips
    // ════════════════════════════════════════════════════════════════════════

    /** Filled chip (quick actions, category filters). */
    public TextView chip(String text, Runnable onClick) {
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextSize(ThemeManager.TEXT_CAPTION);
        chip.setTextColor(theme.chipText);
        chip.setTypeface(null, Typeface.BOLD);
        chip.setPadding(dp(14), dp(8), dp(14), dp(8));
        chip.setBackground(pill(theme.chipBg, dp(20)));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> onClick.run());
        return chip;
    }

    /** Outline chip (AI suggestions). */
    public TextView outlineChip(String text, Runnable onClick) {
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextSize(ThemeManager.TEXT_CAPTION);
        chip.setTextColor(theme.chipOutline);
        chip.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable bg = pill(Color.TRANSPARENT, dp(18));
        bg.setStroke(dp(1), theme.chipOutline);
        chip.setBackground(bg);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> onClick.run());
        return chip;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Cards
    // ════════════════════════════════════════════════════════════════════════

    public MaterialCardView card() {
        return card(14, 6);
    }

    public MaterialCardView card(int hMarginDp, int vMarginDp) {
        MaterialCardView c = new MaterialCardView(ctx);
        c.setRadius(dp(16));
        c.setCardElevation(dp(2));
        c.setCardBackgroundColor(theme.surface);
        c.setStrokeColor(theme.stroke);
        c.setStrokeWidth(1);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.setMargins(dp(hMarginDp), dp(vMarginDp), dp(hMarginDp), dp(vMarginDp));
        c.setLayoutParams(lp);
        return c;
    }

    public LinearLayout cardBody() {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(dp(16), dp(16), dp(16), dp(16));
        return ll;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Skeleton / Shimmer
    // ════════════════════════════════════════════════════════════════════════

    /**
     * Creates a shimmering skeleton line — animated width block that pulsates.
     * @param widthWeight 0..1 fraction of parent width
     * @param heightDp    height in dp
     * @param phaseMs     stagger offset for wave effect (0, 150, 300, …)
     */
    public View skeletonLine(float widthWeight, int heightDp, int phaseMs) {
        View v = new View(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(theme.skeletonBase);
        bg.setCornerRadius(dp(6));
        v.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(heightDp), widthWeight);
        lp.setMargins(0, 0, 0, dp(8));
        v.setLayoutParams(lp);

        ObjectAnimator anim = ObjectAnimator.ofFloat(v, "alpha", 1f, 0.25f);
        anim.setDuration(900);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setStartDelay(phaseMs);
        anim.start();

        return v;
    }

    /** Builds a full skeleton card placeholder with N shimmering lines. */
    public MaterialCardView skeletonCard(int lines) {
        MaterialCardView card = card();
        LinearLayout body = cardBody();
        for (int i = 0; i < lines; i++) {
            float width = i == 0 ? 0.5f : (0.6f + i * 0.1f);
            body.addView(skeletonLine(Math.min(width, 0.95f), i == 0 ? 14 : 10, i * 150));
        }
        card.addView(body);
        return card;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Layout helpers
    // ════════════════════════════════════════════════════════════════════════

    public LinearLayout row() {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        ll.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ll.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        return ll;
    }

    public View spacer() {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return v;
    }

    public View vGap(int dp) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(dp)));
        return v;
    }

    public View divider() {
        View v = new View(ctx);
        v.setBackgroundColor(theme.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, 1);
        lp.setMargins(0, dp(6), 0, dp(6));
        v.setLayoutParams(lp);
        return v;
    }

    /** Sheet drag handle bar. */
    public View handle() {
        View v = new View(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(theme.stroke);
        bg.setCornerRadius(dp(4));
        v.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(4));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, dp(8), 0, dp(16));
        v.setLayoutParams(lp);
        return v;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Badge
    // ════════════════════════════════════════════════════════════════════════

    public TextView badge(String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(ThemeManager.TEXT_CAPTION);
        tv.setTextColor(theme.badgeText);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(8), dp(3), dp(8), dp(3));
        tv.setBackground(pill(theme.badgeBg, dp(12)));
        return tv;
    }

    /** Small tag (ROOT, HEAVY, etc.) */
    public TextView tag(String text, int bgColor, int textColor) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(9);
        tv.setTextColor(textColor);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(5), dp(2), dp(5), dp(2));
        tv.setBackground(pill(bgColor, dp(6)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp.setMargins(dp(6), 0, 0, 0);
        tv.setLayoutParams(lp);
        return tv;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Drawables
    // ════════════════════════════════════════════════════════════════════════

    public GradientDrawable pill(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(color);
        bg.setCornerRadius(radius);
        return bg;
    }

    public GradientDrawable outlinedInput() {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(theme.surface);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), theme.stroke);
        return bg;
    }

    // ════════════════════════════════════════════════════════════════════════
    // Internal
    // ════════════════════════════════════════════════════════════════════════

    public int dp(int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }
}
