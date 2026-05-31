package com.willykez.fileorganizer;

/**
 * Represents the current logical state of the application.
 * The UI renders exclusively based on this — no ad-hoc show/hide logic.
 *
 * Transitions:
 *  EMPTY → SCANNING → IDLE
 *  IDLE ↔ STAGING  (adding/removing from cart)
 *  STAGING → PREVIEWING → EXECUTING → RESULTS
 *  RESULTS → IDLE (after dismissing or undoing)
 */
public enum AppState {

    /** No metadata. Show full-screen empty-state CTA. */
    EMPTY,

    /** Storage scan running. Show skeleton placeholders. */
    SCANNING,

    /** Has metadata, cart is empty. Dashboard visible, cart bar disabled. */
    IDLE,

    /** Has items in the Action Cart. Cart bar shows count + "Queued". */
    STAGING,

    /** Showing preview bottom sheet with the planned operations. */
    PREVIEWING,

    /** Commands executing in background. Execution sheet visible. */
    EXECUTING,

    /** All commands finished. Results sheet showing summary + Undo button. */
    RESULTS
}
