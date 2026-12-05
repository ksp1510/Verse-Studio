package com.versestudio.memory.application;

/**
 * Whether the writer has the companion switched on, answered by the companion module so
 * this module needn't depend on it. While it's off, nothing is sent for meaning search.
 */
public interface CompanionAccess {

    boolean allows(String userId);
}
