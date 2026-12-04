package com.versestudio.common.web;

import org.slf4j.MDC;

/** Access to the current request's correlation ID (set by {@link RequestIdFilter}). */
public final class RequestIds {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private RequestIds() {
    }

    public static String current() {
        return MDC.get(MDC_KEY);
    }
}
