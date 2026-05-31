package com.willykez.fileorganizer;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Represents a set of planned file operations produced by a dry-run of a command.
 * No filesystem changes happen until the plan is handed to CommandEngine.execute().
 *
 * Users can toggle individual {@link Op#included} flags in the Preview UI before
 * confirming, which filters what actually runs.
 */
public class ActionPlan {

    // ── Operation types ───────────────────────────────────────────────────────

    public static class Op {
        public enum Type { MOVE, SOFT_DELETE, CREATE_DIR }

        /** Short unique id for stable list-view keying. */
        public final String id = UUID.randomUUID().toString().substring(0, 8);
        public final Type   type;
        public final String srcPath;
        public final String dstPath;   // null for SOFT_DELETE / CREATE_DIR
        public final String fileName;
        public final long   sizeBytes;

        /** User can uncheck this in the Preview sheet. Default true. */
        public boolean included = true;

        Op(Type t, String src, String dst, String name, long size) {
            type = t; srcPath = src; dstPath = dst; fileName = name; sizeBytes = size;
        }

        // ── Display helpers ───────────────────────────────────────────────────

        public String emoji() {
            switch (type) {
                case MOVE:        return "📦";
                case SOFT_DELETE: return "🗑️";
                case CREATE_DIR:  return "📁";
                default:          return "•";
            }
        }

        public String label() {
            switch (type) {
                case MOVE:
                    String destDir = dstPath != null
                            ? new File(dstPath).getParentFile().getName() : "?";
                    return fileName + " → " + destDir + "/";
                case SOFT_DELETE:
                    return fileName + "  (" + AppUtil.formatSize(sizeBytes) + ")";
                default:
                    return fileName;
            }
        }

        /** Build the inverse operation for the Undo Ledger. */
        public Op reversed() {
            if (type == Type.MOVE && dstPath != null) {
                return new Op(Type.MOVE, dstPath, srcPath, new File(dstPath).getName(), sizeBytes);
            }
            // SOFT_DELETE reverse is a MOVE from trash back to original.
            // dstPath is filled in by FileSystemRouter after execution.
            return new Op(Type.MOVE, dstPath != null ? dstPath : srcPath, srcPath, fileName, sizeBytes);
        }
    }

    // ── Plan ─────────────────────────────────────────────────────────────────

    public final CommandType command;
    public final String      title;
    public final List<Op>    ops = new ArrayList<>();

    public ActionPlan(CommandType command) {
        this.command = command;
        this.title   = command.displayName;
    }

    // ── Factory methods ───────────────────────────────────────────────────────

    public void addMove(String src, String dst, long size) {
        ops.add(new Op(Op.Type.MOVE, src, dst, new File(src).getName(), size));
    }

    public void addDelete(String src, long size) {
        ops.add(new Op(Op.Type.SOFT_DELETE, src, null, new File(src).getName(), size));
    }

    // ── Accessors ─────────────────────────────────────────────────────────────

    public List<Op> included() {
        List<Op> r = new ArrayList<>();
        for (Op op : ops) if (op.included) r.add(op);
        return r;
    }

    public int includedCount() {
        int n = 0;
        for (Op op : ops) if (op.included) n++;
        return n;
    }

    public long estimatedBytesFreed() {
        long total = 0;
        for (Op op : ops) if (op.included && op.type == Op.Type.SOFT_DELETE) total += op.sizeBytes;
        return total;
    }

    public long estimatedBytesMoved() {
        long total = 0;
        for (Op op : ops) if (op.included && op.type == Op.Type.MOVE) total += op.sizeBytes;
        return total;
    }

    public boolean isEmpty() { return ops.isEmpty(); }
}
