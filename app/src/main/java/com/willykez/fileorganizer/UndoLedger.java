package com.willykez.fileorganizer;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Persistent undo history — survives app restarts.
 *
 * After each execution, the caller pushes a {@link Snapshot} containing the
 * reverse operations (e.g., if a file was moved A→B, the reverse is B→A).
 * Calling {@link #undo(FileSystemRouter)} pops the latest snapshot and replays
 * the reverse ops through the FileSystemRouter.
 *
 * Backed by {@link SharedPreferences} JSON so no Room dependency is needed.
 * Limited to the last {@link #MAX_SNAPSHOTS} entries to bound storage.
 */
public class UndoLedger {

    private static final String PREFS_NAME  = "undo_ledger";
    private static final String KEY_LEDGER  = "snapshots";
    private static final int    MAX_SNAPSHOTS = 10;

    // ── Data model ────────────────────────────────────────────────────────────

    public static class ReverseOp {
        public String type;      // "MOVE" or "RESTORE"
        public String fromPath;
        public String toPath;    // for MOVE/RESTORE, where to put it back

        ReverseOp() {}
        ReverseOp(String type, String from, String to) {
            this.type = type; this.fromPath = from; this.toPath = to;
        }
    }

    public static class Snapshot {
        public String        commandLabel;
        public long          timestamp;
        public List<ReverseOp> ops = new ArrayList<>();
        public int           totalOps;   // total (some may have been excluded in preview)

        Snapshot() {}
        Snapshot(String label, int total) {
            this.commandLabel = label;
            this.timestamp    = System.currentTimeMillis();
            this.totalOps     = total;
        }

        public String timeLabel() {
            return new SimpleDateFormat("MMM d, HH:mm", Locale.US).format(new Date(timestamp));
        }
    }

    // ── Fields ────────────────────────────────────────────────────────────────

    private final SharedPreferences prefs;
    private final Gson gson;
    private final Deque<Snapshot> stack = new ArrayDeque<>();

    public UndoLedger(Context ctx) {
        prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        gson  = FileOrganizerApp.gson;
        load();
    }

    // ── Push ─────────────────────────────────────────────────────────────────

    /**
     * Record the reverse of a set of executed {@link ActionPlan.Op}s.
     * Must be called on a background thread (does I/O).
     *
     * @param label       Human-readable command name for the Undo prompt.
     * @param executedOps Ops actually executed (included == true, completed without error).
     * @param router      Needed to know where trash files landed.
     */
    public void push(String label, List<ActionPlan.Op> executedOps) {
        Snapshot snap = new Snapshot(label, executedOps.size());
        for (ActionPlan.Op op : executedOps) {
            if (op.type == ActionPlan.Op.Type.MOVE && op.dstPath != null) {
                snap.ops.add(new ReverseOp("MOVE", op.dstPath, op.srcPath));
            } else if (op.type == ActionPlan.Op.Type.SOFT_DELETE && op.dstPath != null) {
                // dstPath is filled in by CommandEngine after trash() returns the trash path
                snap.ops.add(new ReverseOp("RESTORE", op.dstPath, op.srcPath));
            }
        }
        if (!snap.ops.isEmpty()) {
            stack.push(snap);
            while (stack.size() > MAX_SNAPSHOTS) stack.pollLast();
            save();
        }
    }

    // ── Undo ─────────────────────────────────────────────────────────────────

    /**
     * Pops and replays the latest snapshot in reverse through the FileSystemRouter.
     * Must be called on a background thread.
     * @return summary string for display (e.g., "Reversed 12 ops").
     */
    public String undo(FileSystemRouter router) {
        if (stack.isEmpty()) return "Nothing to undo.";
        Snapshot snap = stack.pop();
        save();
        int done = 0;
        for (ReverseOp op : snap.ops) {
            boolean ok;
            if ("RESTORE".equals(op.type)) {
                ok = router.restore(op.fromPath, op.toPath);
            } else {
                // MOVE: fromPath → toPath
                ok = router.move(new File(op.fromPath), AppUtil.resolveConflict(new File(op.toPath)));
            }
            if (ok) done++;
        }
        return "↩ Reversed " + done + " of " + snap.ops.size() + " ops from "" + snap.commandLabel + """;
    }

    // ── Accessors ─────────────────────────────────────────────────────────────

    public boolean canUndo()    { return !stack.isEmpty(); }
    public Snapshot peekTop()   { return stack.isEmpty() ? null : stack.peek(); }
    public int size()           { return stack.size(); }

    // ── Persistence ───────────────────────────────────────────────────────────

    private void save() {
        String json = gson.toJson(new ArrayList<>(stack));
        prefs.edit().putString(KEY_LEDGER, json).apply();
    }

    private void load() {
        String json = prefs.getString(KEY_LEDGER, null);
        if (json == null || json.isEmpty()) return;
        try {
            Type listType = new TypeToken<List<Snapshot>>() {}.getType();
            List<Snapshot> list = gson.fromJson(json, listType);
            if (list != null) {
                for (int i = list.size() - 1; i >= 0; i--) stack.push(list.get(i));
            }
        } catch (Exception ignored) {}
    }
}
