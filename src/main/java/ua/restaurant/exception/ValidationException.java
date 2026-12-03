package ua.restaurant.exception;

import ua.restaurant.loader.LoadResult.FieldViolation;

import java.util.List;

public class ValidationException extends RuntimeException {

    private final List<FieldViolation> violations;

    public ValidationException(String message, List<FieldViolation> violations) {
        super(message);
        this.violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public List<FieldViolation> getViolations() {
        return violations;
    }
}