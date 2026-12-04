package com.versestudio.collections.domain;

/** Published after a collection is deleted, so sync can record a tombstone. */
public record CollectionDeletedEvent(String userId, String collectionId) {
}
