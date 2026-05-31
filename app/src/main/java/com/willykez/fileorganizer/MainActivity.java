package com.willykez.fileorganizer;

import android.Manifest;
import android.animation.*;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;
import com.google.gson.Gson;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;
import java.util.stream.Collectors;

public class MainActivity extends AppCompatActivity {

    private static final int PERM_CODE = 100;

    // ── Core dependencies ──────────────────────────────────────────────────
    private ThemeManager    theme;
    private UIFactory       uif;
    private StorageManager  storageManager;
    private CommandEngine   commandEngine;
    private FileSystemRouter fileRouter;
    private UndoLedger      undoLedger;
    private Gson            gson;

    // ── Data ───────────────────────────────────────────────────────────────
    private List<FileModel>   metadata     = new ArrayList<>();
    private final List<CartItem>   cart    = new ArrayList<>();
    private final List<ChatMessage> chatHistory = new ArrayList<>();
    private AppState currentState = AppState.EMPTY;

    // ── Root + page views ──────────────────────────────────────────────────
    private FrameLayout  rootView;
    private View         emptyStateView;
    private View         skeletonView;
    private ScrollView   dashboardScrollView;
    private LinearLayout dashboardContent;
    private TextView     skeletonScanLabel;

    // ── Cart bar ───────────────────────────────────────────────────────────
    private TextView cartBarBtn;

    // ── Storage stats ──────────────────────────────────────────────────────
    private LinearProgressIndicator storageBar;
    private TextView storageUsedTv, storageFreeTv, storageTotalTv, fileStatsTv;

    // ── AI Chat sheet (persisted while open) ──────────────────────────────
    private LinearLayout chatMessagesLayout;
    private ScrollView   chatScrollView;

    // ══════════════════════════════════════════════════════════════════════
    // Inner models
    // ══════════════════════════════════════════════════════════════════════

    private static class CartItem {
        final String      id = UUID.randomUUID().toString();
        final CommandType command;
        CartItem(CommandType c) { this.command = c; }
    }

    /** A single turn in the AI chat. Parses [SUGGEST:CMD] tags from the raw text. */
    private static class ChatMessage {
        enum Role { USER, ASSISTANT }
        final Role   role;
        final String rawText;
        final String displayText;   // raw minus [SUGGEST:...] tag
        final CommandType suggested; // extracted from tag, may be null
        final long   timestamp;

        ChatMessage(Role r, String raw) {
            role      = r;
            rawText   = raw;
            timestamp = System.currentTimeMillis();
            // Extract [SUGGEST:COMMAND_NAME]
            Matcher m = Pattern.compile("\\[SUGGEST:(\\w+)]").matcher(raw);
            CommandType found = null;
            String display    = raw;
            if (m.find()) {
                try { found = CommandType.valueOf(m.group(1)); } catch (Exception ignored) {}
                display = raw.replace(m.group(0), "").trim();
            }
            displayText = display;
            suggested   = found;
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // Lifecycle
    // ══════════════════════════════════════════════════════════════════════

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            getWindow().setStatusBarColor(0xFF0D4A24);
        }

        theme          = new ThemeManager(this);
        uif            = new UIFactory(this, theme);
        storageManager = new StorageManager(this);
        commandEngine  = new CommandEngine(this);
        fileRouter     = new FileSystemRouter();
        undoLedger     = new UndoLedger(this);
        gson           = FileOrganizerApp.gson;

        buildUI();
        requestPermissions();
        refreshStorageBar();

        if (storageManager.hasMetadata()) {
            applyState(AppState.SCANNING);
            new Thread(() -> {
                metadata = storageManager.load();
                runOnUiThread(() -> {
                    updateFileStats();
                    applyState(metadata.isEmpty() ? AppState.EMPTY : AppState.IDLE);
                });
            }).start();
        } else {
            applyState(AppState.EMPTY);
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // UI Construction
    // ══════════════════════════════════════════════════════════════════════

    private void buildUI() {
        rootView = new FrameLayout(this);
        rootView.setBackgroundColor(theme.bg);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        page.addView(buildToolbar());

        FrameLayout contentFrame = new FrameLayout(this);
        contentFrame.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        emptyStateView      = buildEmptyState();
        skeletonView        = buildSkeleton();
        dashboardScrollView = buildDashboard();

        contentFrame.addView(dashboardScrollView);
        contentFrame.addView(skeletonView);
        contentFrame.addView(emptyStateView);
        page.addView(contentFrame);
        rootView.addView(page);
        rootView.addView(buildAiFab());
        rootView.addView(buildCartBar());
        setContentView(rootView);
    }

    // ─── Toolbar ─────────────────────────────────────────────────────────────

    private View buildToolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(theme.primaryDark);
        bar.setPadding(dp(18), getStatusBarHeight() + dp(10), dp(14), dp(12));

        TextView icon = uif.text(22, "🗂️", theme.cartBarText);
        icon.setPadding(0, 0, dp(10), 0);
        bar.addView(icon);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutParams(new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f));
        titles.addView(uif.bold(ThemeManager.TEXT_HEADER, "File Organizer AI", theme.cartBarText));
        titles.addView(uif.text(ThemeManager.TEXT_CAPTION, "Smart storage manager", 0xBBFFFFFF));
        bar.addView(titles);

        View scanBtn = uif.button(UIFactory.ButtonStyle.SECONDARY, "🔍 Scan", this::startScan);
        ((TextView) scanBtn).setTextColor(theme.cartBarText);
        ((GradientDrawable) scanBtn.getBackground()).setStroke(dp(1), 0x55FFFFFF);
        scanBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        bar.addView(scanBtn);
        return bar;
    }

    // ─── Empty state ──────────────────────────────────────────────────────────

    private View buildEmptyState() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(40), 0, dp(40), dp(120));
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView emojiTv = uif.text(64, "📂", theme.text1);
        emojiTv.setGravity(Gravity.CENTER);
        emojiTv.setPadding(0, 0, 0, dp(16));
        root.addView(emojiTv);

        TextView headline = uif.bold(ThemeManager.TEXT_TITLE, "Your storage, organized", theme.text1);
        headline.setGravity(Gravity.CENTER);
        headline.setPadding(0, 0, 0, dp(10));
        root.addView(headline);

        TextView sub = uif.text(ThemeManager.TEXT_BODY,
                "Scan your device to find duplicates,\nfree up space, and organize media.", theme.text2);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 0, 0, dp(32));
        root.addView(sub);

        root.addView(uif.wideButton("🔍  Scan Device Storage", this::startScan));
        return root;
    }

    // ─── Skeleton ─────────────────────────────────────────────────────────────

    private View buildSkeleton() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(8), 0, 0);
        root.setBackgroundColor(theme.bg);
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout scanRow = new LinearLayout(this);
        scanRow.setOrientation(LinearLayout.HORIZONTAL);
        scanRow.setGravity(Gravity.CENTER_VERTICAL);
        scanRow.setPadding(dp(20), dp(12), dp(20), dp(6));

        CircularProgressIndicator spin = new CircularProgressIndicator(this);
        spin.setIndeterminate(true);
        spin.setIndicatorColor(theme.primary);
        spin.setTrackColor(theme.divider);
        LinearLayout.LayoutParams spinLP = new LinearLayout.LayoutParams(dp(18), dp(18));
        spinLP.setMargins(0, 0, dp(10), 0);
        spin.setLayoutParams(spinLP);
        scanRow.addView(spin);

        skeletonScanLabel = uif.text(ThemeManager.TEXT_BODY, "Indexing storage…", theme.text2);
        scanRow.addView(skeletonScanLabel);
        root.addView(scanRow);

        root.addView(uif.skeletonCard(3));
        root.addView(uif.skeletonCard(2));
        root.addView(uif.skeletonCard(4));
        root.addView(uif.skeletonCard(3));
        return root;
    }

    // ─── Dashboard ────────────────────────────────────────────────────────────

    private ScrollView buildDashboard() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dashboardContent = new LinearLayout(this);
        dashboardContent.setOrientation(LinearLayout.VERTICAL);
        dashboardContent.setPadding(0, dp(8), 0, dp(150));
        dashboardContent.addView(buildStorageCard());
        dashboardContent.addView(buildQuickActionsCard());
        dashboardContent.addView(buildBrowseButton());
        sv.addView(dashboardContent);
        return sv;
    }

    private View buildStorageCard() {
        MaterialCardView card = uif.card();
        LinearLayout body = uif.cardBody();

        LinearLayout hdr = uif.row();
        hdr.addView(uif.header("💾  Storage"));
        hdr.addView(uif.spacer());
        fileStatsTv = uif.text(ThemeManager.TEXT_CAPTION, "", theme.text2);
        hdr.addView(fileStatsTv);
        body.addView(hdr);
        body.addView(uif.vGap(10));

        storageBar = new LinearProgressIndicator(this);
        storageBar.setMax(100);
        storageBar.setProgress(0);
        storageBar.setTrackColor(theme.divider);
        storageBar.setIndicatorColor(theme.primary);
        LinearLayout.LayoutParams barLP = new LinearLayout.LayoutParams(UIFactory.MATCH, dp(8));
        barLP.setMargins(0, 0, 0, dp(8));
        storageBar.setLayoutParams(barLP);
        body.addView(storageBar);

        LinearLayout labRow = uif.row();
        storageUsedTv = uif.text(ThemeManager.TEXT_CAPTION, "Used: —", theme.text1);
        storageUsedTv.setTypeface(null, Typeface.BOLD);
        storageFreeTv = uif.text(ThemeManager.TEXT_CAPTION, "Free: —", theme.text2);
        labRow.addView(storageUsedTv);
        labRow.addView(uif.spacer());
        labRow.addView(storageFreeTv);
        body.addView(labRow);
        body.addView(uif.vGap(2));
        storageTotalTv = uif.text(ThemeManager.TEXT_CAPTION, "", theme.hint);
        body.addView(storageTotalTv);
        card.addView(body);
        return card;
    }

    private View buildQuickActionsCard() {
        MaterialCardView card = uif.card();
        LinearLayout body = uif.cardBody();
        body.addView(uif.header("⚡  Quick Actions"));
        body.addView(uif.vGap(10));

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        Object[][] actions = {
            {"📸","Screenshots", CommandType.MOVE_SCREENSHOTS},
            {"👯","Duplicates",  CommandType.DELETE_DUPLICATES},
            {"🧹","Cache",       CommandType.DELETE_CACHE},
            {"📅","By Date",     CommandType.ORGANIZE_BY_DATE},
            {"🐘","Large Files", CommandType.MOVE_LARGE_FILES},
            {"🗑️","Empty Dirs", CommandType.DELETE_EMPTY_FOLDERS},
            {"💬","WhatsApp",   CommandType.MOVE_WHATSAPP_IMAGES},
            {"📊","Analyze",    CommandType.ANALYZE_STORAGE_USAGE},
        };

        for (Object[] a : actions) {
            CommandType cmd = (CommandType) a[2];
            TextView chip = uif.chip(a[0] + " " + a[1], () -> addToCart(cmd));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
            lp.setMargins(0, 0, dp(8), 0);
            chip.setLayoutParams(lp);
            row.addView(chip);
        }
        hsv.addView(row);
        body.addView(hsv);
        card.addView(body);
        return card;
    }

    private View buildBrowseButton() {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(dp(14), dp(4), dp(14), dp(4));

        TextView btn = uif.button(UIFactory.ButtonStyle.SECONDARY,
                "📋  Browse All Commands", this::openCommandBrowserSheet);
        btn.setLayoutParams(new LinearLayout.LayoutParams(UIFactory.MATCH, UIFactory.WRAP));
        wrapper.addView(btn);

        int trashCnt = fileRouter.trashCount();
        if (trashCnt > 0) {
            wrapper.addView(uif.vGap(8));
            TextView trashTv = uif.text(ThemeManager.TEXT_CAPTION,
                    "🗑️ Trash: " + trashCnt + " files (" + AppUtil.formatSize(fileRouter.trashSize()) + ")  — tap to manage",
                    theme.text2);
            trashTv.setGravity(Gravity.CENTER);
            trashTv.setOnClickListener(v -> showTrashOptions());
            wrapper.addView(trashTv);
        }
        return wrapper;
    }

    // ─── AI FAB ───────────────────────────────────────────────────────────────

    private View buildAiFab() {
        TextView fab = new TextView(this);
        fab.setText("✨");
        fab.setTextSize(22);
        fab.setGravity(Gravity.CENTER);
        fab.setClickable(true);
        fab.setFocusable(true);
        fab.setBackground(uif.pill(theme.primary, dp(28)));
        fab.setElevation(dp(6));
        fab.setOnClickListener(v -> openAIChatSheet());

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(56), dp(56));
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.setMargins(0, 0, dp(20), dp(84) + getNavBarHeight());
        fab.setLayoutParams(lp);

        ObjectAnimator py = ObjectAnimator.ofFloat(fab, "translationY", 0f, -dp(4), 0f);
        py.setDuration(2200);
        py.setRepeatCount(ValueAnimator.INFINITE);
        py.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        py.start();
        return fab;
    }

    // ─── Cart bar ─────────────────────────────────────────────────────────────

    private View buildCartBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(theme.bg);

        View topLine = new View(this);
        topLine.setBackgroundColor(theme.stroke);
        topLine.setLayoutParams(new LinearLayout.LayoutParams(UIFactory.MATCH, 1));
        bar.addView(topLine);

        LinearLayout inner = new LinearLayout(this);
        inner.setPadding(dp(16), dp(10), dp(16), dp(10) + getNavBarHeight());
        cartBarBtn = uif.wideButton("Add commands to queue", this::onCartBarTapped);
        cartBarBtn.setEnabled(false);
        cartBarBtn.setBackground(uif.pill(theme.cartBarDisabled, dp(28)));
        inner.addView(cartBarBtn);
        bar.addView(inner);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        bar.setLayoutParams(lp);
        return bar;
    }

    // ══════════════════════════════════════════════════════════════════════
    // State machine
    // ══════════════════════════════════════════════════════════════════════

    private void applyState(AppState s) {
        currentState = s;
        emptyStateView.setVisibility(s == AppState.EMPTY ? View.VISIBLE : View.GONE);
        skeletonView.setVisibility(s == AppState.SCANNING ? View.VISIBLE : View.GONE);
        dashboardScrollView.setVisibility(
                (s == AppState.IDLE || s == AppState.STAGING
                        || s == AppState.RESULTS || s == AppState.EXECUTING) ? View.VISIBLE : View.GONE);
        updateCartBar();
    }

    // ══════════════════════════════════════════════════════════════════════
    // Action Cart
    // ══════════════════════════════════════════════════════════════════════

    private void addToCart(CommandType cmd) {
        for (CartItem i : cart) {
            if (i.command == cmd) { showSnackbar(cmd.emoji + " " + cmd.displayName + " already queued"); return; }
        }
        cart.add(new CartItem(cmd));
        applyState(AppState.STAGING);
        showSnackbar(cmd.emoji + "  " + cmd.displayName + " added  ·  " + cart.size() + " queued");
    }

    private void clearCart() {
        cart.clear();
        applyState(metadata.isEmpty() ? AppState.EMPTY : AppState.IDLE);
    }

    private void updateCartBar() {
        boolean has = !cart.isEmpty();
        cartBarBtn.setText(has
                ? "▶  " + cart.size() + " Action" + (cart.size() == 1 ? "" : "s") + " Queued  →  Preview"
                : "Add commands to queue");
        cartBarBtn.setEnabled(has);
        cartBarBtn.setBackground(uif.pill(has ? theme.cartBarBg : theme.cartBarDisabled, dp(28)));
    }

    private void onCartBarTapped() {
        if (cart.isEmpty() || !ensureMetadata()) return;
        openPreviewSheet();
    }

    // ══════════════════════════════════════════════════════════════════════
    // Scanning
    // ══════════════════════════════════════════════════════════════════════

    private void startScan() {
        if (!AppUtil.hasFullStorageAccess()) AppUtil.requestManageStorage(this);
        applyState(AppState.SCANNING);
        new Thread(() -> {
            long[] last = {0};
            metadata = storageManager.scanAll((cnt, name) -> {
                long now = System.currentTimeMillis();
                if (now - last[0] > 400) { last[0] = now;
                    final int c = cnt;
                    runOnUiThread(() -> { if (skeletonScanLabel != null)
                        skeletonScanLabel.setText("Indexing…  " + AppUtil.formatCount(c) + " files"); });
                }
            });
            storageManager.save(metadata);
            runOnUiThread(() -> {
                updateFileStats(); refreshStorageBar();
                applyState(metadata.isEmpty() ? AppState.EMPTY : AppState.IDLE);
                long fc = metadata.stream().filter(f -> !f.isDirectory).count();
                showSnackbar("✅ Scan complete — " + AppUtil.formatCount((int) fc) + " files indexed");
            });
        }).start();
    }

    private void refreshStorageBar() {
        new Thread(() -> {
            StorageManager.StorageStats s = StorageManager.getDeviceStats();
            runOnUiThread(() -> {
                storageBar.setProgress(s.usedPercent());
                storageUsedTv.setText("Used: " + s.usedLabel() + "  (" + s.usedPercent() + "%)");
                storageFreeTv.setText("Free: " + s.freeLabel());
                storageTotalTv.setText("Total: " + s.totalLabel());
                int col = s.usedFraction > 0.9f ? theme.error
                        : s.usedFraction > 0.75f ? theme.warning : theme.primary;
                storageBar.setIndicatorColor(col);
                storageUsedTv.setTextColor(col);
            });
        }).start();
    }

    private void updateFileStats() {
        if (metadata == null || metadata.isEmpty()) { fileStatsTv.setText(""); return; }
        long files = metadata.stream().filter(f -> !f.isDirectory).count();
        long size  = metadata.stream().mapToLong(f -> f.sizeBytes).sum();
        fileStatsTv.setText(AppUtil.formatCount((int) files) + " files · " + AppUtil.formatSize(size));
    }

    // ══════════════════════════════════════════════════════════════════════
    //  AI CHAT SHEET
    // ══════════════════════════════════════════════════════════════════════

    private void openAIChatSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        sheet.setContentView(buildChatSheetContent(sheet));
        sheet.getBehavior().setPeekHeight(getResources().getDisplayMetrics().heightPixels);
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();

        // If fresh session, show greeting
        if (chatHistory.isEmpty()) {
            ChatMessage greeting = new ChatMessage(ChatMessage.Role.ASSISTANT,
                    "Hi! I'm your File Organizer AI. 👋\n\n" +
                    "I can help you:\n" +
                    "- Organize and clean your storage\n" +
                    "- Find and queue commands to run\n" +
                    "- Write scripts or explain anything about your files\n\n" +
                    "Try asking: *\"list all commands\"* or *\"how do I free up space?\"*");
            chatHistory.add(greeting);
            renderMessage(greeting);
        }
    }

    private View buildChatSheetContent(BottomSheetDialog sheet) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.surface);
        root.setLayoutParams(new ViewGroup.LayoutParams(UIFactory.MATCH,
                getResources().getDisplayMetrics().heightPixels));

        // ── Chat header ──────────────────────────────────────────────────
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(theme.primaryDark);
        header.setPadding(dp(16), dp(14), dp(12), dp(14));

        TextView hTitle = uif.bold(ThemeManager.TEXT_HEADER, "✨  AI Assistant", theme.cartBarText);
        hTitle.setLayoutParams(new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f));
        header.addView(hTitle);

        // Cart count badge
        if (!cart.isEmpty()) {
            TextView cartBadge = uif.text(ThemeManager.TEXT_CAPTION,
                    "🛒 " + cart.size(), 0xFFFFFFFF);
            cartBadge.setPadding(dp(8), dp(4), dp(8), dp(4));
            cartBadge.setBackground(uif.pill(0x44FFFFFF, dp(12)));
            LinearLayout.LayoutParams cbLP = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
            cbLP.setMargins(0, 0, dp(8), 0);
            cartBadge.setLayoutParams(cbLP);
            header.addView(cartBadge);
        }

        // Clear chat button
        TextView clearBtn = uif.text(ThemeManager.TEXT_CAPTION, "🗑️ Clear", 0xCCFFFFFF);
        clearBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
        clearBtn.setOnClickListener(v -> confirmClearChat());
        header.addView(clearBtn);

        // Close button
        TextView closeBtn = uif.text(ThemeManager.TEXT_CAPTION, "✕", 0xCCFFFFFF);
        closeBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
        closeBtn.setTextSize(18);
        closeBtn.setOnClickListener(v -> sheet.dismiss());
        header.addView(closeBtn);
        root.addView(header);

        // ── Messages area ────────────────────────────────────────────────
        chatMessagesLayout = new LinearLayout(this);
        chatMessagesLayout.setOrientation(LinearLayout.VERTICAL);
        chatMessagesLayout.setPadding(dp(12), dp(8), dp(12), dp(8));

        chatScrollView = new ScrollView(this);
        chatScrollView.setLayoutParams(new LinearLayout.LayoutParams(UIFactory.MATCH, 0, 1f));
        chatScrollView.setFillViewport(true);
        chatScrollView.addView(chatMessagesLayout);
        root.addView(chatScrollView);

        // Re-render existing history
        for (ChatMessage msg : chatHistory) renderMessage(msg);

        // ── Input bar ────────────────────────────────────────────────────
        LinearLayout inputBar = new LinearLayout(this);
        inputBar.setOrientation(LinearLayout.VERTICAL);
        inputBar.setBackgroundColor(theme.surface);

        // Suggestion chips row
        HorizontalScrollView suggHsv = new HorizontalScrollView(this);
        suggHsv.setHorizontalScrollBarEnabled(false);
        suggHsv.setPadding(dp(12), dp(6), dp(12), dp(4));
        LinearLayout suggRow = new LinearLayout(this);
        suggRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] suggestions = {
            "list all commands", "how do I free up space?",
            "delete duplicates", "organize my photos", "analyze storage", "clean WhatsApp"
        };
        for (String s : suggestions) {
            TextView chip = uif.outlineChip(s, () -> sendChatMessage(s));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
            clp.setMargins(0, 0, dp(6), 0);
            chip.setLayoutParams(clp);
            suggRow.addView(chip);
        }
        suggHsv.addView(suggRow);
        inputBar.addView(suggHsv);

        View divLine = new View(this);
        divLine.setBackgroundColor(theme.stroke);
        divLine.setLayoutParams(new LinearLayout.LayoutParams(UIFactory.MATCH, 1));
        inputBar.addView(divLine);

        // Text field + send
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(dp(12), dp(8), dp(12), dp(8) + getNavBarHeight());

        EditText chatInput = new EditText(this);
        chatInput.setHint("Ask anything…");
        chatInput.setHintTextColor(theme.hint);
        chatInput.setTextColor(theme.text1);
        chatInput.setTextSize(ThemeManager.TEXT_BODY);
        chatInput.setBackground(uif.outlinedInput());
        chatInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        chatInput.setMaxLines(4);
        chatInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout.LayoutParams inputLP = new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f);
        inputLP.setMargins(0, 0, dp(8), 0);
        chatInput.setLayoutParams(inputLP);
        inputRow.addView(chatInput);

        // Send button
        TextView sendBtn = new TextView(this);
        sendBtn.setText("➤");
        sendBtn.setTextSize(20);
        sendBtn.setTextColor(theme.cartBarText);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setBackground(uif.pill(theme.primary, dp(22)));
        sendBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        sendBtn.setOnClickListener(v -> {
            String text = chatInput.getText().toString().trim();
            if (!text.isEmpty()) {
                sendChatMessage(text);
                chatInput.setText("");
                hideKeyboard(chatInput);
            }
        });
        chatInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                sendBtn.performClick();
                return true;
            }
            return false;
        });
        inputRow.addView(sendBtn);
        inputBar.addView(inputRow);
        root.addView(inputBar);
        return root;
    }

    // ── Chat message sending ──────────────────────────────────────────────────

    private void sendChatMessage(String userText) {
        if (userText.trim().isEmpty()) return;

        // Handle "list commands" locally for instant response
        String lower = userText.toLowerCase(Locale.ROOT).trim();
        if ((lower.contains("list") && lower.contains("command"))
                || lower.equals("what can you do")
                || lower.contains("show commands")
                || lower.contains("available commands")) {
            ChatMessage userMsg = new ChatMessage(ChatMessage.Role.USER, userText);
            chatHistory.add(userMsg);
            renderMessage(userMsg);
            ChatMessage listReply = new ChatMessage(ChatMessage.Role.ASSISTANT, buildCommandListResponse());
            chatHistory.add(listReply);
            renderMessage(listReply);
            scrollChatToBottom();
            return;
        }

        ChatMessage userMsg = new ChatMessage(ChatMessage.Role.USER, userText);
        chatHistory.add(userMsg);
        renderMessage(userMsg);

        // Show typing indicator
        View typingIndicator = buildTypingIndicator();
        chatMessagesLayout.addView(typingIndicator);
        scrollChatToBottom();

        // Build Gemini-format history
        List<Map<String, Object>> geminiHistory = buildGeminiHistory();
        String deviceSummary = buildDeviceSummary();

        new Thread(() -> {
            String reply;
            try {
                if (AppUtil.isConnected(this)) {
                    reply = commandEngine.chatWithGemini(geminiHistory, deviceSummary);
                } else {
                    reply = "I'm offline right now. I can still help — try tapping a quick action or browsing commands. [no_suggest]";
                }
            } catch (Exception e) {
                reply = "Sorry, I had trouble connecting to the AI. Error: " + e.getMessage()
                        + "\n\nYou can still browse and run commands manually.";
            }
            final String finalReply = reply;
            runOnUiThread(() -> {
                chatMessagesLayout.removeView(typingIndicator);
                ChatMessage aiMsg = new ChatMessage(ChatMessage.Role.ASSISTANT, finalReply);
                chatHistory.add(aiMsg);
                renderMessage(aiMsg);
                scrollChatToBottom();
            });
        }).start();
    }

    private String buildCommandListResponse() {
        StringBuilder sb = new StringBuilder("Here are all executable commands:\n\n");
        CommandType.Category lastCat = null;
        for (CommandType cmd : CommandType.values()) {
            if (cmd == CommandType.UNKNOWN) continue;
            if (cmd.category != lastCat) {
                sb.append("\n**").append(getCategoryEmoji(cmd.category))
                  .append("  ").append(cmd.category.label).append("**\n");
                lastCat = cmd.category;
            }
            sb.append("- ").append(cmd.emoji).append(" *").append(cmd.displayName).append("* — ").append(cmd.description).append("\n");
        }
        sb.append("\nTap any command name or say \"run [command name]\" to queue it.");
        return sb.toString();
    }

    private List<Map<String, Object>> buildGeminiHistory() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (ChatMessage msg : chatHistory) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("role", msg.role == ChatMessage.Role.USER ? "user" : "model");
            m.put("parts", Collections.singletonList(
                    Collections.singletonMap("text", msg.rawText)));
            result.add(m);
        }
        return result;
    }

    private String buildDeviceSummary() {
        if (metadata.isEmpty()) return "No scan data yet.";
        long files = metadata.stream().filter(f -> !f.isDirectory).count();
        long size  = metadata.stream().mapToLong(f -> f.sizeBytes).sum();
        Map<String, Long> byCat = metadata.stream()
                .filter(f -> !f.isDirectory)
                .collect(Collectors.groupingBy(f -> f.category != null ? f.category : "OTHER", Collectors.counting()));
        StringBuilder sb = new StringBuilder();
        sb.append(AppUtil.formatCount((int)files)).append(" files, ").append(AppUtil.formatSize(size)).append(" total. ");
        byCat.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(5)
                .forEach(e -> sb.append(e.getKey()).append(':').append(e.getValue()).append(' '));
        StorageManager.StorageStats s = StorageManager.getDeviceStats();
        sb.append("| ").append(s.usedPercent()).append("% storage used.");
        return sb.toString();
    }

    // ── Message rendering ─────────────────────────────────────────────────────

    private void renderMessage(ChatMessage msg) {
        if (chatMessagesLayout == null) return;
        boolean isUser = msg.role == ChatMessage.Role.USER;

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bLP = new LinearLayout.LayoutParams(UIFactory.MATCH, UIFactory.WRAP);
        bLP.setMargins(0, dp(6), 0, dp(6));
        bubble.setLayoutParams(bLP);
        bubble.setGravity(isUser ? Gravity.END : Gravity.START);

        if (isUser) {
            // User bubble: right-aligned, primary color
            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams iLP = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
            iLP.gravity = Gravity.END;
            iLP.setMargins(dp(60), 0, 0, 0);
            inner.setLayoutParams(iLP);
            inner.setBackground(uif.pill(theme.primaryLight, dp(14)));
            inner.setPadding(dp(12), dp(10), dp(12), dp(10));

            TextView userTv = uif.text(ThemeManager.TEXT_BODY, msg.displayText, theme.primaryDark);
            inner.addView(userTv);
            bubble.addView(inner);
        } else {
            // AI bubble: left-aligned, surface color
            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams iLP = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
            iLP.gravity = Gravity.START;
            iLP.setMargins(0, 0, dp(60), 0);
            inner.setLayoutParams(iLP);
            GradientDrawable aiBg = uif.pill(theme.surface2, dp(14));
            aiBg.setStroke(1, theme.stroke);
            inner.setBackground(aiBg);
            inner.setPadding(dp(12), dp(10), dp(12), dp(10));

            // AI label
            TextView aiLabel = uif.text(ThemeManager.TEXT_CAPTION, "✨ AI", theme.primary);
            aiLabel.setTypeface(null, Typeface.BOLD);
            aiLabel.setPadding(0, 0, 0, dp(6));
            inner.addView(aiLabel);

            // Parse and render text content (handles code blocks, bold, lists)
            parseAndRenderInto(inner, msg.displayText);

            // Command suggestion chip
            if (msg.suggested != null && msg.suggested != CommandType.UNKNOWN) {
                inner.addView(uif.vGap(8));
                inner.addView(buildCommandSuggestionChip(msg.suggested));
            }

            // Timestamp
            String timeStr = new SimpleDateFormat("HH:mm", Locale.US).format(new Date(msg.timestamp));
            TextView timeTv = uif.text(ThemeManager.TEXT_CAPTION, timeStr, theme.hint);
            timeTv.setPadding(0, dp(4), 0, 0);
            inner.addView(timeTv);
            bubble.addView(inner);
        }

        chatMessagesLayout.addView(bubble);
    }

    /**
     * Parses markdown-lite text into a series of Views added to {@code container}:
     *  - ```lang\n...\n``` → code artifact block
     *  - **text** → bold TextView
     *  - *text* → italic TextView
     *  - "- item" lines → bulleted list
     *  - plain text → normal TextView
     */
    private void parseAndRenderInto(LinearLayout container, String text) {
        String[] codeSegments = text.split("```");
        boolean inCode = false;
        for (String segment : codeSegments) {
            if (inCode) {
                // First line may be a language identifier
                String lang = "";
                String code = segment.trim();
                int nl = code.indexOf('\n');
                if (nl > 0) {
                    String firstLine = code.substring(0, nl).trim();
                    if (firstLine.matches("[a-zA-Z+#]+") && firstLine.length() <= 10) {
                        lang = firstLine;
                        code = code.substring(nl + 1).trim();
                    }
                }
                container.addView(buildCodeArtifact(code, lang.isEmpty() ? "code" : lang));
            } else if (!segment.trim().isEmpty()) {
                container.addView(buildTextBlock(segment.trim()));
            }
            inCode = !inCode;
        }
    }

    private View buildTextBlock(String text) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);

        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                block.addView(uif.vGap(4));
                continue;
            }

            if (trimmed.startsWith("- ") || trimmed.startsWith("• ")) {
                // Bullet item
                LinearLayout row = uif.row();
                row.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(UIFactory.MATCH, UIFactory.WRAP);
                rlp.setMargins(0, dp(2), 0, dp(2));
                row.setLayoutParams(rlp);
                TextView dot = uif.text(ThemeManager.TEXT_BODY, "•", theme.primary);
                dot.setPadding(0, 0, dp(8), 0);
                dot.setTypeface(null, Typeface.BOLD);
                row.addView(dot);
                String itemText = trimmed.substring(2);
                row.addView(buildStyledTextView(itemText));
                block.addView(row);
            } else if (trimmed.startsWith("**") && trimmed.endsWith("**")) {
                // Bold header line
                String content = trimmed.substring(2, trimmed.length() - 2);
                TextView tv = uif.text(ThemeManager.TEXT_BODY, content, theme.text1);
                tv.setTypeface(null, Typeface.BOLD);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(UIFactory.MATCH, UIFactory.WRAP);
                tlp.setMargins(0, dp(6), 0, dp(2));
                tv.setLayoutParams(tlp);
                block.addView(tv);
            } else {
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(UIFactory.MATCH, UIFactory.WRAP);
                tlp.setMargins(0, dp(1), 0, dp(1));
                View tv = buildStyledTextView(trimmed);
                tv.setLayoutParams(tlp);
                block.addView(tv);
            }
        }
        return block;
    }

    /** Renders a single line with inline *italic* and **bold** support. */
    private TextView buildStyledTextView(String text) {
        // Simple approach: strip markers, apply bold/italic via SpannableString
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        Pattern p = Pattern.compile("(\\*\\*(.+?)\\*\\*|\\*(.+?)\\*)");
        Matcher m = p.matcher(text);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) ssb.append(text.substring(last, m.start()));
            if (m.group(1).startsWith("**")) {
                int s = ssb.length();
                ssb.append(m.group(2));
                ssb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), s, ssb.length(), 0);
            } else {
                int s = ssb.length();
                ssb.append(m.group(3));
                ssb.setSpan(new android.text.style.StyleSpan(Typeface.ITALIC), s, ssb.length(), 0);
            }
            last = m.end();
        }
        if (last < text.length()) ssb.append(text.substring(last));

        TextView tv = new TextView(this);
        tv.setText(ssb.length() > 0 ? ssb : text);
        tv.setTextSize(ThemeManager.TEXT_BODY);
        tv.setTextColor(theme.text1);
        return tv;
    }

    /**
     * Renders a code block in "artifact" style:
     *  ┌─────────────────────────────┐
     *  │ JAVA                  📋 Copy│
     *  │ monospace code text         │
     *  └─────────────────────────────┘
     */
    private View buildCodeArtifact(String code, String language) {
        int codeBg    = theme.isDark ? 0xFF0D1117 : 0xFF1E1E2E;
        int codeText  = 0xFF4EC9B0;   // teal — language-agnostic highlight

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(UIFactory.MATCH, UIFactory.WRAP);
        blp.setMargins(0, dp(8), 0, dp(8));
        block.setLayoutParams(blp);
        GradientDrawable blockBg = uif.pill(codeBg, dp(10));
        blockBg.setStroke(1, 0xFF333333);
        block.setBackground(blockBg);

        // ── Header row ───────────────────────────────────────────────────
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(dp(12), dp(8), dp(12), dp(8));
        headerRow.setBackgroundColor(0xFF161B22);

        TextView langLabel = new TextView(this);
        langLabel.setText(language.toUpperCase(Locale.ROOT));
        langLabel.setTextSize(ThemeManager.TEXT_CAPTION);
        langLabel.setTextColor(0xFF8B949E);
        langLabel.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        langLabel.setLayoutParams(new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f));
        headerRow.addView(langLabel);

        final String finalCode = code;
        TextView copyBtn = new TextView(this);
        copyBtn.setText("📋  Copy");
        copyBtn.setTextSize(ThemeManager.TEXT_CAPTION);
        copyBtn.setTextColor(0xFF8B949E);
        copyBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("code", finalCode));
            copyBtn.setText("✅ Copied!");
            copyBtn.postDelayed(() -> copyBtn.setText("📋  Copy"), 2000);
            showSnackbar("Code copied to clipboard");
        });
        headerRow.addView(copyBtn);
        block.addView(headerRow);

        // ── Code text ────────────────────────────────────────────────────
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        TextView codeTv = new TextView(this);
        codeTv.setText(code);
        codeTv.setTextSize(12);
        codeTv.setTextColor(codeText);
        codeTv.setTypeface(Typeface.MONOSPACE);
        codeTv.setPadding(dp(12), dp(10), dp(12), dp(12));
        hsv.addView(codeTv);
        block.addView(hsv);
        return block;
    }

    /** Builds a tappable chip that queues a command from an AI suggestion. */
    private View buildCommandSuggestionChip(CommandType cmd) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(uif.pill(theme.chipBg, dp(12)));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
        rlp.setMargins(0, dp(4), 0, 0);
        row.setLayoutParams(rlp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f));
        info.addView(uif.text(ThemeManager.TEXT_CAPTION, "AI Suggests:", theme.primary));
        TextView cmdLbl = uif.bold(ThemeManager.TEXT_BODY, cmd.emoji + "  " + cmd.displayName, theme.text1);
        info.addView(cmdLbl);
        row.addView(info);

        TextView queueBtn = uif.text(ThemeManager.TEXT_CAPTION, "+ Queue", theme.primary);
        queueBtn.setTypeface(null, Typeface.BOLD);
        queueBtn.setPadding(dp(10), dp(6), dp(6), dp(6));
        queueBtn.setOnClickListener(v -> {
            addToCart(cmd);
            queueBtn.setText("✓ Queued");
            queueBtn.setTextColor(theme.success);
        });
        row.addView(queueBtn);
        return row;
    }

    /** Animated "typing" indicator (three pulsing dots). */
    private View buildTypingIndicator() {
        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.HORIZONTAL);
        bubble.setGravity(Gravity.CENTER_VERTICAL);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
        bubble.setBackground(uif.pill(theme.surface2, dp(14)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
        blp.setMargins(0, dp(6), 0, dp(6));
        bubble.setLayoutParams(blp);

        for (int i = 0; i < 3; i++) {
            View dot = new View(this);
            GradientDrawable db = new GradientDrawable();
            db.setShape(GradientDrawable.OVAL);
            db.setColor(theme.primary);
            dot.setBackground(db);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
            dlp.setMargins(0, 0, dp(4), 0);
            dot.setLayoutParams(dlp);

            ObjectAnimator anim = ObjectAnimator.ofFloat(dot, "translationY", 0f, -dp(5), 0f);
            anim.setDuration(600);
            anim.setStartDelay(i * 150L);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.start();
            bubble.addView(dot);
        }
        return bubble;
    }

    private void scrollChatToBottom() {
        if (chatScrollView != null)
            chatScrollView.post(() -> chatScrollView.fullScroll(View.FOCUS_DOWN));
    }

    private void confirmClearChat() {
        new AlertDialog.Builder(this)
                .setTitle("Clear Chat")
                .setMessage("Delete all chat history with the AI?")
                .setPositiveButton("Clear", (d, w) -> {
                    chatHistory.clear();
                    if (chatMessagesLayout != null) chatMessagesLayout.removeAllViews();
                    showSnackbar("Chat cleared");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ══════════════════════════════════════════════════════════════════════
    // Command Browser Sheet
    // ══════════════════════════════════════════════════════════════════════

    private void openCommandBrowserSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        sheet.setContentView(buildCommandBrowserContent(sheet));
        sheet.getBehavior().setPeekHeight(getResources().getDisplayMetrics().heightPixels * 3 / 4);
        sheet.show();
    }

    private View buildCommandBrowserContent(BottomSheetDialog sheet) {
        LinearLayout root = sheetRoot();
        root.addView(uif.handle());

        LinearLayout hdr = uif.row();
        hdr.addView(uif.header("📋  All Commands"));
        hdr.addView(uif.spacer());
        hdr.addView(uif.button(UIFactory.ButtonStyle.GHOST, "Done", sheet::dismiss));
        root.addView(hdr);
        root.addView(uif.vGap(10));

        EditText search = new EditText(this);
        search.setHint("🔍  Search commands…");
        search.setHintTextColor(theme.hint);
        search.setTextColor(theme.text1);
        search.setTextSize(ThemeManager.TEXT_BODY);
        search.setBackground(uif.outlinedInput());
        search.setPadding(dp(12), dp(10), dp(12), dp(10));
        search.setLayoutParams(new LinearLayout.LayoutParams(UIFactory.MATCH, UIFactory.WRAP));
        root.addView(search);
        root.addView(uif.vGap(10));

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(UIFactory.MATCH, 0, 1f));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        Map<CommandType, View> rowMap = new LinkedHashMap<>();
        Map<CommandType.Category, LinearLayout> catMap = new LinkedHashMap<>();

        for (CommandType.Category cat : CommandType.Category.values()) {
            List<CommandType> cmds = CommandType.byCategory(cat);
            if (cmds.isEmpty()) continue;

            TextView catHdr = uif.text(ThemeManager.TEXT_BODY,
                    getCategoryEmoji(cat) + "  " + cat.label, theme.primary);
            catHdr.setTypeface(null, Typeface.BOLD);
            catHdr.setPadding(dp(4), dp(14), dp(4), dp(6));
            list.addView(catHdr);

            LinearLayout catContent = new LinearLayout(this);
            catContent.setOrientation(LinearLayout.VERTICAL);
            catMap.put(cat, catContent);

            for (CommandType cmd : cmds) {
                View row = buildCommandBrowserRow(cmd, sheet);
                rowMap.put(cmd, row);
                catContent.addView(row);
            }
            list.addView(catContent);
            list.addView(uif.divider());
        }

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                String q = s.toString().toLowerCase(Locale.ROOT).trim();
                for (Map.Entry<CommandType, View> e : rowMap.entrySet()) {
                    CommandType cmd = e.getKey();
                    boolean match = q.isEmpty()
                            || cmd.displayName.toLowerCase(Locale.ROOT).contains(q)
                            || cmd.description.toLowerCase(Locale.ROOT).contains(q)
                            || cmd.name().toLowerCase(Locale.ROOT).contains(q);
                    e.getValue().setVisibility(match ? View.VISIBLE : View.GONE);
                }
                for (Map.Entry<CommandType.Category, LinearLayout> e : catMap.entrySet()) {
                    LinearLayout content = e.getValue();
                    boolean any = false;
                    for (int i = 0; i < content.getChildCount(); i++) {
                        if (content.getChildAt(i).getVisibility() == View.VISIBLE) { any = true; break; }
                    }
                    content.setVisibility(any ? View.VISIBLE : View.GONE);
                }
            }
        });

        sv.addView(list);
        root.addView(sv);
        return root;
    }

    private View buildCommandBrowserRow(CommandType cmd, BottomSheetDialog sheet) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(8), dp(4), dp(8));
        row.setClickable(true);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f));

        LinearLayout nameRow = uif.row();
        TextView name = uif.text(ThemeManager.TEXT_BODY, cmd.emoji + "  " + cmd.displayName, theme.text1);
        name.setTypeface(null, Typeface.BOLD);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f));
        nameRow.addView(name);
        if (cmd.requiresRoot) nameRow.addView(uif.tag("ROOT", 0xFFFDECEC, 0xFFB71C1C));
        else if (cmd.estimatedCost == CommandType.Cost.HIGH) nameRow.addView(uif.tag("HEAVY", 0xFFFFF3E0, 0xFFE65100));
        info.addView(nameRow);
        info.addView(uif.text(ThemeManager.TEXT_CAPTION, cmd.description, theme.text2));

        boolean inCart = cart.stream().anyMatch(i -> i.command == cmd);
        TextView addBtn = uif.text(ThemeManager.TEXT_CAPTION,
                inCart ? "✓ Queued" : "+ Add", inCart ? theme.success : theme.primary);
        addBtn.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams abLP = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
        abLP.setMargins(dp(8), 0, 0, 0);
        addBtn.setLayoutParams(abLP);

        row.addView(info);
        row.addView(addBtn);
        row.setOnClickListener(v -> {
            addToCart(cmd);
            boolean nowIn = cart.stream().anyMatch(i -> i.command == cmd);
            addBtn.setText(nowIn ? "✓ Queued" : "+ Add");
            addBtn.setTextColor(nowIn ? theme.success : theme.primary);
        });
        return row;
    }

    // ══════════════════════════════════════════════════════════════════════
    // Preview Sheet
    // ══════════════════════════════════════════════════════════════════════

    private void openPreviewSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = sheetRoot();
        root.addView(uif.handle());
        root.addView(uif.header("🔍  Building Preview…"));
        root.addView(uif.vGap(16));

        CircularProgressIndicator prog = new CircularProgressIndicator(this);
        prog.setIndeterminate(true);
        prog.setIndicatorColor(theme.primary);
        prog.setTrackColor(theme.divider);
        LinearLayout.LayoutParams pLP = new LinearLayout.LayoutParams(UIFactory.WRAP, UIFactory.WRAP);
        pLP.gravity = Gravity.CENTER_HORIZONTAL;
        prog.setLayoutParams(pLP);
        root.addView(prog);

        sheet.setContentView(root);
        sheet.getBehavior().setPeekHeight(getResources().getDisplayMetrics().heightPixels * 3 / 4);
        sheet.show();

        List<CartItem> snapshot = new ArrayList<>(cart);
        new Thread(() -> {
            List<ActionPlan> plans = new ArrayList<>();
            for (CartItem item : snapshot)
                plans.add(commandEngine.buildPlan(item.command, metadata));
            runOnUiThread(() -> {
                root.removeAllViews();
                buildPreviewContent(plans, root, sheet);
            });
        }).start();
    }

    private void buildPreviewContent(List<ActionPlan> plans, LinearLayout root, BottomSheetDialog sheet) {
        root.addView(uif.handle());

        long totalOps   = plans.stream().mapToLong(p -> p.ops.size()).sum();
        long totalFreed = plans.stream().mapToLong(ActionPlan::estimatedBytesFreed).sum();
        long totalMoved = plans.stream().mapToLong(ActionPlan::estimatedBytesMoved).sum();

        root.addView(uif.header("🔍  Preview — " + totalOps + " Operations"));
        root.addView(uif.vGap(4));

        StringBuilder summaryText = new StringBuilder();
        if (totalFreed > 0) summaryText.append("Frees ~").append(AppUtil.formatSize(totalFreed));
        if (totalMoved > 0) {
            if (summaryText.length() > 0) summaryText.append("  ·  ");
            summaryText.append("Moves ~").append(AppUtil.formatSize(totalMoved));
        }
        if (summaryText.length() > 0)
            root.addView(uif.caption(summaryText.toString()));

        root.addView(uif.vGap(12));
        root.addView(uif.divider());

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(UIFactory.MATCH, 0, 1f));
        LinearLayout opsList = new LinearLayout(this);
        opsList.setOrientation(LinearLayout.VERTICAL);

        for (ActionPlan plan : plans) {
            TextView planHdr = uif.text(ThemeManager.TEXT_BODY,
                    plan.command.emoji + "  " + plan.title, theme.primary);
            planHdr.setTypeface(null, Typeface.BOLD);
            planHdr.setPadding(dp(4), dp(12), dp(4), dp(4));
            opsList.addView(planHdr);

            if (plan.isEmpty()) {
                opsList.addView(uif.text(ThemeManager.TEXT_CAPTION, "  Nothing to do.", theme.hint));
            } else {
                List<ActionPlan.Op> display = plan.ops.size() > 20 ? plan.ops.subList(0, 20) : plan.ops;
                for (ActionPlan.Op op : display) opsList.addView(buildOpRow(op));
                if (plan.ops.size() > 20) {
                    int rest = plan.ops.size() - 20;
                    opsList.addView(uif.text(ThemeManager.TEXT_CAPTION,
                            "  …and " + rest + " more", theme.hint));
                }
            }
            opsList.addView(uif.divider());
        }
        sv.addView(opsList);
        root.addView(sv);
        root.addView(uif.vGap(12));

        LinearLayout btnRow = uif.row();
        btnRow.addView(uif.button(UIFactory.ButtonStyle.GHOST, "Clear Queue", () -> {
            clearCart(); sheet.dismiss();
        }));
        btnRow.addView(uif.spacer());

        long included = plans.stream().mapToLong(ActionPlan::includedCount).sum();
        btnRow.addView(uif.button(UIFactory.ButtonStyle.PRIMARY,
                "▶  Execute " + included + " Ops", () -> {
                    sheet.dismiss();
                    openExecutionSheet(plans);
                }));
        root.addView(btnRow);
    }

    private View buildOpRow(ActionPlan.Op op) {
        LinearLayout row = uif.row();
        row.setPadding(dp(8), dp(5), dp(4), dp(5));

        CheckBox cb = new CheckBox(this);
        cb.setChecked(op.included);
        cb.setButtonTintList(ColorStateList.valueOf(theme.primary));
        cb.setOnCheckedChangeListener((v, c) -> op.included = c);
        row.addView(cb);

        TextView lbl = uif.text(ThemeManager.TEXT_CAPTION, op.label(), theme.text1);
        lbl.setLayoutParams(new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f));
        lbl.setPadding(dp(6), 0, 0, 0);
        row.addView(lbl);
        return row;
    }

    // ══════════════════════════════════════════════════════════════════════
    // Execution Sheet
    // ══════════════════════════════════════════════════════════════════════

    private void openExecutionSheet(List<ActionPlan> plans) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        sheet.setCancelable(false);

        LinearLayout root = sheetRoot();
        root.addView(uif.handle());
        root.addView(uif.header("⚙️  Running Operations…"));
        root.addView(uif.vGap(12));

        Map<ActionPlan, TextView> statusIcons = new LinkedHashMap<>();
        for (ActionPlan plan : plans) {
            LinearLayout row = uif.row();
            row.setPadding(0, dp(5), 0, dp(5));
            row.addView(uif.text(ThemeManager.TEXT_BODY, plan.command.emoji + "  ", theme.text2));
            TextView lbl = uif.text(ThemeManager.TEXT_BODY, plan.title, theme.text2);
            lbl.setLayoutParams(new LinearLayout.LayoutParams(0, UIFactory.WRAP, 1f));
            row.addView(lbl);
            TextView icon = uif.text(ThemeManager.TEXT_BODY, "⏳", theme.hint);
            statusIcons.put(plan, icon);
            row.addView(icon);
            root.addView(row);
        }

        root.addView(uif.vGap(14));
        LinearProgressIndicator bar = new LinearProgressIndicator(this);
        bar.setMax(plans.size());
        bar.setProgress(0);
        bar.setTrackColor(theme.divider);
        bar.setIndicatorColor(theme.primary);
        root.addView(bar);
        root.addView(uif.vGap(8));

        TextView logTv = uif.text(ThemeManager.TEXT_CAPTION, "Starting…", theme.text2);
        root.addView(logTv);

        TextView summaryTv = uif.bold(ThemeManager.TEXT_BODY, "", theme.text1);
        summaryTv.setVisibility(View.GONE);
        root.addView(summaryTv);
        root.addView(uif.vGap(12));

        LinearLayout doneRow = uif.row();
        doneRow.setVisibility(View.GONE);
        root.addView(doneRow);

        sheet.setContentView(root);
        sheet.getBehavior().setPeekHeight(getResources().getDisplayMetrics().heightPixels * 3 / 4);
        sheet.show();

        applyState(AppState.EXECUTING);

        new Thread(() -> {
            int done = 0;
            long freed = 0, moved = 0;
            List<ActionPlan.Op> allExec = new ArrayList<>();

            for (ActionPlan plan : plans) {
                final int idx = done;
                runOnUiThread(() -> {
                    bar.setProgress(idx);
                    logTv.setText("▶ " + plan.title + "…");
                });
                try {
                    CommandEngine.ExecResult res = commandEngine.executePlan(plan, fileRouter,
                            (d, total, name) -> runOnUiThread(() -> logTv.setText(name)));
                    freed += res.bytesFreed;
                    moved += res.bytesMoved;
                    allExec.addAll(plan.included());
                    final TextView ic = statusIcons.get(plan);
                    runOnUiThread(() -> { if (ic != null) ic.setText(res.filesAffected > 0 ? "✅" : "—"); });
                } catch (Exception e) {
                    final TextView ic = statusIcons.get(plan);
                    runOnUiThread(() -> { if (ic != null) ic.setText("❌"); });
                }
                done++;
            }

            undoLedger.push("Batch (" + plans.size() + ")", allExec);
            clearCart();
            refreshStorageBar();

            final long f = freed, m = moved;
            runOnUiThread(() -> {
                bar.setProgress(plans.size());
                logTv.setVisibility(View.GONE);
                StringBuilder sum = new StringBuilder("✅  Complete");
                if (f > 0) sum.append(" · freed ").append(AppUtil.formatSize(f));
                if (m > 0) sum.append(" · moved ").append(AppUtil.formatSize(m));
                summaryTv.setText(sum.toString());
                summaryTv.setVisibility(View.VISIBLE);

                if (undoLedger.canUndo()) {
                    UndoLedger.Snapshot top = undoLedger.peekTop();
                    String undoLbl = "↩ Undo (" + (top != null ? top.ops.size() : 0) + " ops)";
                    doneRow.addView(uif.button(UIFactory.ButtonStyle.SECONDARY, undoLbl, () -> {
                        sheet.dismiss(); runUndo();
                    }));
                }
                doneRow.addView(uif.spacer());
                doneRow.addView(uif.button(UIFactory.ButtonStyle.PRIMARY, "Done", () -> {
                    sheet.dismiss(); applyState(AppState.IDLE);
                }));
                doneRow.setVisibility(View.VISIBLE);
                applyState(AppState.RESULTS);
            });
        }).start();
    }

    // ══════════════════════════════════════════════════════════════════════
    // Undo & Trash
    // ══════════════════════════════════════════════════════════════════════

    private void runUndo() {
        showSnackbar("↩ Undoing changes…");
        new Thread(() -> {
            String msg = undoLedger.undo(fileRouter);
            refreshStorageBar();
            runOnUiThread(() -> showSnackbar(msg));
        }).start();
    }

    private void showTrashOptions() {
        new AlertDialog.Builder(this)
                .setTitle("🗑️ In-App Trash")
                .setMessage(fileRouter.trashCount() + " files (" + AppUtil.formatSize(fileRouter.trashSize()) + ")\n\n"
                        + "Files here can be restored via Undo or permanently deleted.")
                .setPositiveButton("Empty Trash", (d, w) -> new Thread(() -> {
                    long freed = fileRouter.purgeExpiredTrash(0);
                    runOnUiThread(() -> { refreshStorageBar();
                        showSnackbar("Trash emptied · freed " + AppUtil.formatSize(freed)); });
                }).start())
                .setNegativeButton("Keep", null)
                .show();
    }

    // ══════════════════════════════════════════════════════════════════════
    // Permissions
    // ══════════════════════════════════════════════════════════════════════

    private void requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            AppUtil.requestManageStorage(this);
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                                     Manifest.permission.WRITE_EXTERNAL_STORAGE}, PERM_CODE);
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // Utilities
    // ══════════════════════════════════════════════════════════════════════

    private boolean ensureMetadata() {
        if (metadata.isEmpty()) metadata = storageManager.load();
        if (metadata.isEmpty()) {
            showSnackbar("Scan storage first — tap 🔍 Scan");
            startScan();
            return false;
        }
        return true;
    }

    private void showSnackbar(String msg) {
        Snackbar.make(rootView, msg, Snackbar.LENGTH_SHORT)
                .setBackgroundTint(theme.isDark ? 0xFF1E3326 : 0xFF1A2420)
                .setTextColor(0xFFE8F5E9)
                .show();
    }

    private LinearLayout sheetRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.surface);
        root.setPadding(dp(20), dp(4), dp(20), dp(20) + getNavBarHeight());
        return root;
    }

    private void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private String getCategoryEmoji(CommandType.Category cat) {
        switch (cat) {
            case ORGANIZATION: return "📂";
            case MOVE:         return "📦";
            case CLEANUP:      return "🧹";
            case SOCIAL:       return "💬";
            case DEVELOPER:    return "💻";
            case ROOT:         return "⚡";
            case ANALYSIS:     return "📊";
            case AUTOMATION:   return "🤖";
            default:           return "📁";
        }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private int getStatusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    private int getNavBarHeight() {
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }
}
