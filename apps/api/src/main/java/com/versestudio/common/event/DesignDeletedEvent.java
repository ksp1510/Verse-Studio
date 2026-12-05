package com.versestudio.common.event;

/** A design was deleted; modules that refer to it let go of it. */
public record DesignDeletedEvent(String userId, String designId) {
}
