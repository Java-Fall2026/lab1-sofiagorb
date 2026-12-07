package ua.restaurant.web;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        int status,
        String error,
        String message,
        String path,
        List<Violation> violations
) {
    public record Violation(String field, String message) {
    }

    public static ApiError of(int status, String error, String message, String path) {
        return new ApiError(status, error, message, path, null);
    }

    public static ApiError withViolations(int status, String error, String message, String path, List<Violation> violations) {
        return new ApiError(status, error, message, path, violations);
    }
}