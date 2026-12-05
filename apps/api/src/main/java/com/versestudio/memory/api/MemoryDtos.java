package com.versestudio.memory.api;

import com.versestudio.memory.application.SemanticStatus.IndexStatus;
import com.versestudio.memory.domain.Memory;
import com.versestudio.memory.domain.MemoryKind;
import com.versestudio.memory.domain.MemorySource;
import com.versestudio.memory.domain.MemoryStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Request and response bodies for /api/v1/memory. */
public final class MemoryDtos {

    private MemoryDtos() {
    }

    public record AddMemoryRequest(@NotNull MemoryKind kind, @NotBlank @Size(max = Memory.MAX_TEXT) String text) {
    }

    /** Omitted fields are unchanged; {@code accept: true} remembers a suggestion. */
    public record UpdateMemoryRequest(MemoryKind kind, @Size(min = 1, max = Memory.MAX_TEXT) String text,
                                      Boolean accept) {
    }

    public record MemoryResponse(String id, MemoryKind kind, String text, MemoryStatus status, MemorySource source,
                                 String conversationId, Instant createdAt, Instant updatedAt) {

        static MemoryResponse from(Memory memory) {
            return new MemoryResponse(memory.id(), memory.kind(), memory.text(), memory.status(), memory.source(),
                    memory.conversationId(), memory.createdAt(), memory.updatedAt());
        }
    }

    public record SettingsBody(@NotNull Boolean memoryEnabled) {
    }

    /**
     * @param index how much of the library the companion can search by meaning; null before it exists
     */
    public record StatusResponse(boolean memoryEnabled, long remembered, long suggested, int limit,
                                 IndexStatus index) {
    }
}
