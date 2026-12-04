package com.versestudio.common.error;

/** Optimistic-concurrency failure: the client's base revision is stale (TDD §11.1, §12). */
public class RevisionConflictException extends DomainException {

    private final long expectedRevision;
    private final long currentRevision;

    public RevisionConflictException(String resourceType, long expectedRevision, long currentRevision) {
        super(ErrorCode.REVISION_CONFLICT,
                resourceType + " was changed elsewhere (expected revision " + expectedRevision
                        + ", current " + currentRevision + "). Both versions are preserved.");
        this.expectedRevision = expectedRevision;
        this.currentRevision = currentRevision;
    }

    public long expectedRevision() {
        return expectedRevision;
    }

    public long currentRevision() {
        return currentRevision;
    }
}
