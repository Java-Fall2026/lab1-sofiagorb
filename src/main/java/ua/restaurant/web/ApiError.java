package ua.restaurant.web;

import ua.restaurant.loader.LoadResult.FieldViolation;

import java.time.Instant;
import java.util.List;

public record ApiError(
        int status,
        String error,
        String message,
        String path,
        Instant timestamp,
        List<FieldViolation> violations
) {
    public ApiError {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public static ApiError of(int status, String error, String message, String path) {
        return new ApiError(status, error, message, path, Instant.now(), List.of());
    }

    public static ApiError withViolations(
            int status,
            String error,
            String message,
            String path,
            List<FieldViolation> violations
    ) {
        return new ApiError(status, error, message, path, Instant.now(), violations);
    }
}