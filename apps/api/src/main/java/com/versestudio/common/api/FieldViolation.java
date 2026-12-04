package com.versestudio.common.api;

/** One failed validation rule, addressed by request field or parameter name. */
public record FieldViolation(String field, String message) {
}
