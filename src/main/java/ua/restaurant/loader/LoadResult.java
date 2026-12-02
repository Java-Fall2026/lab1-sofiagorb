package ua.restaurant.loader;

import java.util.List;
import java.util.stream.Collectors;

public record LoadResult(
        String source,
        int totalRead,
        int addedCount,
        List<RejectedRecord> rejected
) {
    public LoadResult {
        rejected = rejected == null ? List.of() : List.copyOf(rejected);
    }

    public int rejectedCount() {
        return rejected.size();
    }

    public record FieldViolation(
            String field,
            String message
    ) {
        @Override
        public String toString() {
            return String.format("поле '%s' -> %s", field, message);
        }
    }

    public record RejectedRecord(
            int recordNumber,
            List<FieldViolation> violations
    ) {
        public RejectedRecord {
            violations = violations == null ? List.of() : List.copyOf(violations);
        }

        public static RejectedRecord ofSingle(int recordNumber, String field, String message) {
            return new RejectedRecord(recordNumber, List.of(new FieldViolation(field, message)));
        }

        @Override
        public String toString() {
            String details = violations.stream()
                    .map(FieldViolation::toString)
                    .collect(Collectors.joining("; "));
            return String.format("Запис #%d | %s", recordNumber, details);
        }
    }
}