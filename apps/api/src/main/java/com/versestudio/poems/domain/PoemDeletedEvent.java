package com.versestudio.poems.domain;

/**
 * Published after a poem is deleted permanently, so modules that reference
 * poems (collections) can drop it without the poems module depending on them.
 */
public record PoemDeletedEvent(String userId, String poemId) {
}
