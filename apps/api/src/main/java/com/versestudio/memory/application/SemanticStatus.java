package com.versestudio.memory.application;

/** How much of the library the companion can search by meaning, for the Memory page (PRD MEM-07). */
public interface SemanticStatus {

    /**
     * @param available  meaning search can run: an OpenAI key is set and the companion is on
     * @param searchable visible poems the companion can find by meaning
     * @param waiting    visible poems new or changed since they were last understood
     * @param model      the embedding model
     */
    record IndexStatus(boolean available, long searchable, long waiting, String model) {
    }

    /** Null while meaning search doesn't exist on this server. */
    IndexStatus status(String userId);
}
