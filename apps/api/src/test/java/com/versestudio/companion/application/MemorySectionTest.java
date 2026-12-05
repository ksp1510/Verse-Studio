package com.versestudio.companion.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.versestudio.memory.domain.Memory;
import com.versestudio.memory.domain.MemoryKind;
import com.versestudio.memory.domain.MemorySource;
import com.versestudio.memory.domain.MemoryStatus;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MemorySectionTest {

    private static Memory memory(MemoryKind kind, String text) {
        Instant now = Instant.now();
        return new Memory("m", "u", kind, text, MemoryStatus.ACTIVE, MemorySource.WRITER, null, now, now);
    }

    @Test
    void nothingWhenThereAreNoMemories() {
        assertThat(ContextAssembler.memorySection(List.of())).isEmpty();
    }

    @Test
    void groupsByKindInAFixedOrderKeepingNewestFirstWithinEach() {
        String section = ContextAssembler.memorySection(List.of(
                memory(MemoryKind.PROJECT, "Monsoon chapbook"),
                memory(MemoryKind.PREFERENCE, "Blunt feedback"),
                memory(MemoryKind.PROJECT, "Older project\nwith a break")));
        assertThat(section).isEqualTo("""

                # What the writer has asked you to remember

                - [Preferences] Blunt feedback
                - [Projects] Monsoon chapbook
                - [Projects] Older project with a break
                """);
    }

    @Test
    void keepsTheNewestWithinTheBudget() {
        List<Memory> many = IntStream.range(0, 200)
                .mapToObj(i -> memory(MemoryKind.STYLE, "Memory " + i + " " + "x".repeat(250))).toList();
        String section = ContextAssembler.memorySection(many);
        assertThat(section.length()).isLessThan(ContextAssembler.MEMORY_CHARS + 100);
        assertThat(section).contains("Memory 0 ").doesNotContain("Memory 199 ");
    }
}
