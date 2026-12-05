package com.versestudio.companion.application.tools;

import com.versestudio.companion.domain.Reference;
import java.util.List;

/**
 * @param result     sent to the model as JSON
 * @param references the poems and collections it returned, for "Looked at"
 * @param summary    a few words for the record ("4 poems"), never content
 */
public record ToolOutcome(Object result, List<Reference> references, String summary) {
}
