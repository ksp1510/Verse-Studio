package com.versestudio.companion.application;

/** Hears a turn as it happens, for streaming to the browser (ADR 0005 §6). */
public interface TurnListener {

    TurnListener IGNORE = new TurnListener() {
        @Override
        public void onDelta(String text) {
        }

        @Override
        public void onTool(String label) {
        }
    };

    /** More reply text. */
    void onDelta(String text);

    /** The companion is looking something up, e.g. "Searching your poems for “rain”". */
    void onTool(String label);
}
