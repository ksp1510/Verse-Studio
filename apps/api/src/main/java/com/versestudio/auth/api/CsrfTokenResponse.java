package com.versestudio.auth.api;

/** The token value itself travels in the XSRF-TOKEN cookie, not in the body. */
public record CsrfTokenResponse(String headerName) {
}
