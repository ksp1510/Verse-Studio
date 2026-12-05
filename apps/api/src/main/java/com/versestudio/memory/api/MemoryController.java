package com.versestudio.memory.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.common.error.DomainException;
import com.versestudio.common.error.ErrorCode;
import com.versestudio.common.web.FileDownloads;
import com.versestudio.memory.api.MemoryDtos.AddMemoryRequest;
import com.versestudio.memory.api.MemoryDtos.MemoryResponse;
import com.versestudio.memory.api.MemoryDtos.SettingsBody;
import com.versestudio.memory.api.MemoryDtos.StatusResponse;
import com.versestudio.memory.api.MemoryDtos.UpdateMemoryRequest;
import com.versestudio.memory.application.MemoryService;
import com.versestudio.memory.application.SemanticStatus;
import com.versestudio.memory.domain.Memory;
import com.versestudio.memory.domain.MemoryStatus;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** The writer's memories and the Memory page (ADR 0006 §3). */
@RestController
@RequestMapping("/api/v1/memory")
public class MemoryController {

    static final String FORGET_EVERYTHING = "FORGET_EVERYTHING";

    private final MemoryService memories;
    private final ObjectProvider<SemanticStatus> semantic;
    private final JsonMapper json;

    public MemoryController(MemoryService memories, ObjectProvider<SemanticStatus> semantic, JsonMapper json) {
        this.memories = memories;
        this.semantic = semantic;
        this.json = json;
    }

    @GetMapping("/status")
    public ApiResponse<StatusResponse> status(@AuthenticationPrincipal VerseUserPrincipal owner) {
        String userId = owner.id();
        return ApiResponse.ok(new StatusResponse(memories.enabled(userId),
                memories.count(userId, MemoryStatus.ACTIVE), memories.count(userId, MemoryStatus.SUGGESTED),
                MemoryService.LIMIT, semantic.stream().findFirst().map(s -> s.status(userId)).orElse(null)));
    }

    @PutMapping("/settings")
    public ApiResponse<StatusResponse> updateSettings(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                      @Valid @RequestBody SettingsBody body) {
        memories.setEnabled(owner.id(), body.memoryEnabled());
        return status(owner);
    }

    @GetMapping("/memories")
    public ApiResponse<List<MemoryResponse>> list(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                  @RequestParam(defaultValue = "ACTIVE") MemoryStatus status,
                                                  @RequestParam(required = false) String conversationId) {
        return ApiResponse.ok(memories.list(owner.id(), status, conversationId).stream()
                .map(MemoryResponse::from).toList());
    }

    @PostMapping("/memories")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MemoryResponse> add(@AuthenticationPrincipal VerseUserPrincipal owner,
                                           @Valid @RequestBody AddMemoryRequest body) {
        return ApiResponse.ok(MemoryResponse.from(memories.add(owner.id(), body.kind(), body.text())));
    }

    @PatchMapping("/memories/{id}")
    public ApiResponse<MemoryResponse> update(@AuthenticationPrincipal VerseUserPrincipal owner,
                                              @PathVariable String id, @Valid @RequestBody UpdateMemoryRequest body) {
        return ApiResponse.ok(MemoryResponse.from(memories.update(owner.id(), id, body.kind(), body.text(),
                Boolean.TRUE.equals(body.accept()))));
    }

    /** Deletes a memory, or dismisses a suggestion. */
    @DeleteMapping("/memories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal VerseUserPrincipal owner, @PathVariable String id) {
        memories.delete(owner.id(), id);
    }

    /** Forget everything; the confirmation guards against a stray request. */
    @DeleteMapping("/memories")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgetEverything(@AuthenticationPrincipal VerseUserPrincipal owner,
                                 @RequestParam(required = false) String confirm) {
        if (!FORGET_EVERYTHING.equals(confirm)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "To forget everything, confirm with confirm=" + FORGET_EVERYTHING + ".");
        }
        memories.forgetEverything(owner.id());
    }

    @GetMapping("/memories/export")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal VerseUserPrincipal owner) {
        String userId = owner.id();
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("format", "verse-studio-memories");
        file.put("version", 1);
        file.put("memoryEnabled", memories.enabled(userId));
        file.put("remembered", exported(memories.list(userId, MemoryStatus.ACTIVE, null)));
        file.put("suggested", exported(memories.list(userId, MemoryStatus.SUGGESTED, null)));
        byte[] body = json.writerWithDefaultPrettyPrinter().writeValueAsString(file).getBytes(StandardCharsets.UTF_8);
        return FileDownloads.attachment(body, "application/json", "verse-studio-memories.json");
    }

    private static List<Map<String, Object>> exported(List<Memory> list) {
        return list.stream().map(m -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("kind", m.kind());
            item.put("text", m.text());
            item.put("source", m.source());
            item.put("createdAt", m.createdAt());
            item.put("updatedAt", m.updatedAt());
            return item;
        }).toList();
    }
}
