package ua.restaurant.web;

import jakarta.servlet.http.HttpServletRequest;
import ua.restaurant.repository.SortOrder;

import java.util.List;
import java.util.Locale;

public final class ServletUtils {

    private ServletUtils() {
    }

    public static String extractPathSegment(HttpServletRequest req) {
        String pathInfo = req.getPathInfo();
        if (pathInfo == null || pathInfo.equals("/")) {
            return null;
        }
        String trimmed = pathInfo.startsWith("/") ? pathInfo.substring(1) : pathInfo;
        if (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed;
    }

    public static SortOrder parseSortOrder(String orderParam) {
        if (orderParam == null || orderParam.isBlank()) {
            return SortOrder.ASC;
        }
        try {
            return SortOrder.valueOf(orderParam.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid order parameter: '" + orderParam + "'. Allowed: ASC, DESC");
        }
    }

    public static int parseNonNegativeInt(String value, String paramName, int defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < 0) {
                throw new IllegalArgumentException("Parameter '" + paramName + "' must be >= 0");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid integer for parameter '" + paramName + "': " + value);
        }
    }

    public static <T> List<T> paginate(List<T> items, String limitParam, String offsetParam) {
        int offset = parseNonNegativeInt(offsetParam, "offset", 0);
        int limit = parseNonNegativeInt(limitParam, "limit", Integer.MAX_VALUE);
        if (limitParam != null && !limitParam.isBlank() && limit == 0) {
            throw new IllegalArgumentException("Parameter 'limit' must be > 0");
        }
        if (offset >= items.size()) {
            return List.of();
        }
        int toIndex = limit == Integer.MAX_VALUE
                ? items.size()
                : Math.min(items.size(), offset + limit);
        return items.subList(offset, toIndex);
    }
}