package com.versestudio.companion.domain;

/** A poem or collection the companion looked at for a reply (shown as "Looked at: …"). */
public record Reference(Type type, String id, String title) {

    public enum Type {
        POEM,
        COLLECTION
    }
}
