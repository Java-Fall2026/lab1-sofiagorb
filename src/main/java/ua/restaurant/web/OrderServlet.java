package ua.restaurant.web;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.restaurant.model.ReservationStatus;
import ua.restaurant.model.RestaurantOrder;
import ua.restaurant.repository.RestaurantOrderRepository;
import ua.restaurant.repository.SortOrder;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

public class OrderServlet extends HttpServlet {

    private static final Set<String> ALLOWED_PARAMS = Set.of(
            "customerName", "status", "minAmount", "maxAmount", "sort", "order", "limit", "offset"
    );

    private final RestaurantOrderRepository repository;

    public OrderServlet(RestaurantOrderRepository repository) {
        this.repository = Objects.requireNonNull(repository, "RestaurantOrderRepository must not be null");
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);

        if ("stats".equals(segment)) {
            Map<String, Object> stats = Map.of(
                    "totalOrders", repository.size(),
                    "totalRevenue", repository.calculateTotalRevenue(),
                    "countByStatus", repository.countByReservationStatus()
            );
            JsonSupport.write(resp, 200, stats);
            return;
        }

        if (segment != null) {
            String normalizedId = segment.toUpperCase(Locale.ROOT);
            RestaurantOrder order = repository.findByIdentity(normalizedId)
                    .orElseThrow(() -> new NoSuchElementException("Order not found: " + segment));
            JsonSupport.write(resp, 200, order);
            return;
        }

        validateQueryParams(req);

        String customerName = req.getParameter("customerName");
        String statusParam = req.getParameter("status");
        String minAmountParam = req.getParameter("minAmount");
        String maxAmountParam = req.getParameter("maxAmount");

        List<RestaurantOrder> items = filterOrders(customerName, statusParam, minAmountParam, maxAmountParam);
        items = sortOrders(items, req.getParameter("sort"), req.getParameter("order"));
        items = ServletUtils.paginate(items, req.getParameter("limit"), req.getParameter("offset"));

        JsonSupport.write(resp, 200, items);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment != null) {
            throw new MethodNotAllowedException("POST is not allowed on item path");
        }

        RestaurantOrder order = JsonSupport.readValid(req, RestaurantOrder.class);
        repository.add(order);

        String encodedId = URLEncoder.encode(repository.identityOf(order), StandardCharsets.UTF_8);
        resp.setHeader("Location", req.getRequestURI() + "/" + encodedId);
        JsonSupport.write(resp, 201, order);
    }

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment == null) {
            throw new MethodNotAllowedException("PUT requires orderId in path");
        }

        RestaurantOrder order = JsonSupport.readValid(req, RestaurantOrder.class);
        String bodyId = repository.identityOf(order);
        if (!segment.equalsIgnoreCase(bodyId)) {
            throw new IllegalArgumentException(
                    "Path identity '" + segment + "' does not match body identity '" + bodyId + "'"
            );
        }

        RestaurantOrder updated = repository.replace(order);
        JsonSupport.write(resp, 200, updated);
    }
    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment == null) {
            throw new MethodNotAllowedException("DELETE requires orderId in path");
        }

        boolean removed = repository.removeByIdentity(segment.toUpperCase(Locale.ROOT));
        if (!removed) {
            throw new NoSuchElementException("Order not found: " + segment);
        }
        resp.setStatus(204);
    }

    private void validateQueryParams(HttpServletRequest req) {
        for (String paramName : req.getParameterMap().keySet()) {
            if (!ALLOWED_PARAMS.contains(paramName)) {
                throw new IllegalArgumentException("Unknown query parameter: '" + paramName + "'");
            }
        }
    }

    private List<RestaurantOrder> filterOrders(
            String customerName,
            String statusParam,
            String minAmountParam,
            String maxAmountParam
    ) {
        if (statusParam != null) {
            ReservationStatus status = parseStatus(statusParam);
            double minAmount = minAmountParam == null || minAmountParam.isBlank()
                    ? 0.0
                    : parseDouble(minAmountParam, "minAmount");
            return repository.findByStatusAndMinAmount(status, minAmount);
        }

        if (minAmountParam != null || maxAmountParam != null) {
            double min = minAmountParam == null || minAmountParam.isBlank()
                    ? 0.0
                    : parseDouble(minAmountParam, "minAmount");
            double max = maxAmountParam == null || maxAmountParam.isBlank()
                    ? Double.MAX_VALUE
                    : parseDouble(maxAmountParam, "maxAmount");
            return repository.findByTotalAmountRange(min, max);
        }

        if (customerName != null) {
            return repository.findByCustomerNameContaining(customerName);
        }

        return repository.findAll();
    }

    private ReservationStatus parseStatus(String statusParam) {
        if (statusParam.isBlank()) {
            throw new IllegalArgumentException("Parameter 'status' must not be blank");
        }
        try {
            return ReservationStatus.valueOf(statusParam.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid status: '" + statusParam + "'");
        }
    }

    private double parseDouble(String value, String paramName) {
        try {
            double parsed = Double.parseDouble(value.trim());
            if (Double.isNaN(parsed) || Double.isInfinite(parsed) || parsed < 0) {
                throw new IllegalArgumentException("Parameter '" + paramName + "' must be >= 0");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number for parameter '" + paramName + "': " + value);
        }
    }

    private List<RestaurantOrder> sortOrders(List<RestaurantOrder> items, String sortParam, String orderParam) {
        SortOrder order = ServletUtils.parseSortOrder(orderParam);
        if (sortParam == null || sortParam.isBlank()) {
            if (orderParam != null && !orderParam.isBlank()) {
                return repository.findAllSortedByIdentity(order);
            }
            return items;
        }

        Comparator<RestaurantOrder> comparator = switch (sortParam.trim().toLowerCase(Locale.ROOT)) {
            case "orderid", "id" -> Comparator.comparing(RestaurantOrder::getOrderId);
            case "totalamount", "amount" -> Comparator.comparingDouble(RestaurantOrder::getTotalAmount);
            case "discountamount", "discount" -> Comparator.comparingDouble(RestaurantOrder::getDiscountAmount);
            case "date", "reservationdate" -> Comparator.comparing(
                    o -> o.getReservation().getReservationDate()
            );
            default -> throw new IllegalArgumentException(
                    "Invalid sort field: '" + sortParam + "'. Allowed: orderId, totalAmount, discountAmount, date"
            );
        };

        if (order == SortOrder.DESC) {
            comparator = comparator.reversed();
        }
        return items.stream().sorted(comparator).toList();
    }
}