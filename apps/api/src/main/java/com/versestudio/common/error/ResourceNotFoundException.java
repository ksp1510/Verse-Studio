package com.versestudio.common.error;

/**
 * Also used when a resource exists but belongs to someone else, so callers
 * cannot probe for other users' identifiers.
 */
public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String resourceType) {
        super(ErrorCode.NOT_FOUND, resourceType + " not found.");
    }
}
