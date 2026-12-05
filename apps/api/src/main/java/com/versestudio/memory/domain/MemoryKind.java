package com.versestudio.memory.domain;

/** What a memory is about (PRD MEM-01). */
public enum MemoryKind {
    /** Who the writer is: languages, background they choose to share. */
    ABOUT_ME("About me"),
    /** How they like feedback; forms they like or avoid. */
    PREFERENCE("Preferences"),
    /** What they're working on; goals. */
    PROJECT("Projects"),
    /** Images, forms or themes the writer recognises in their work. */
    STYLE("Style");

    private final String label;

    MemoryKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
