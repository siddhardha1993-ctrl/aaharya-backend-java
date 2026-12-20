package com.aaharya.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class ServiceToken {
    private ServiceToken() {}
    public static void require(String configured, String supplied) {
        if (configured == null || configured.length() < 32 || supplied == null ||
            !MessageDigest.isEqual(configured.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8)))
            throw ApiError.unauthorized("Invalid service credentials");
    }
}
