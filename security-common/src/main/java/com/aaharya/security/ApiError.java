package com.aaharya.security;

public class ApiError extends RuntimeException {
    private final int status;
    private final String error;
    public ApiError(int status, String error, String message) {
        super(message);
        this.status = status;
        this.error = error;
    }
    public int status() { return status; }
    public String error() { return error; }
    public static ApiError bad(String message) { return new ApiError(400, "Bad Request", message); }
    public static ApiError unauthorized(String message) { return new ApiError(401, "Unauthorized", message); }
    public static ApiError forbidden(String message) { return new ApiError(403, "Forbidden", message); }
    public static ApiError conflict(String message) { return new ApiError(409, "Conflict", message); }
}
