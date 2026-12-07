package ua.restaurant.web;

import jakarta.servlet.ServletException;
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
import java.util.Objects;
import java.util.Set;

public class OrderServlet extends HttpServlet {

    private static final Set<String> ALLOWED_PARAMS = Set.of(
            "customerName", "status", "minAmount", "maxAmount", "sort", "order", "limit", "offset"
    );

    private static final Map<String, Comparator<RestaurantOrder>> SORT_COMPARATORS = Map.of(
            "orderid", Comparator.comparing(RestaurantOrder::getOrderId),
            "id", Comparator.comparing(RestaurantOrder::getOrderId),
            "totalamount", Comparator.comparingDouble(RestaurantOrder::getTotalAmount),
            "amount", Comparator.comparingDouble(RestaurantOrder::getTotalAmount),
            "discountamount", Comparator.comparingDouble(RestaurantOrder::getDiscountAmount),
            "discount", Comparator.comparingDouble(RestaurantOrder::getDiscountAmount),
            "date", Comparator.comparing(o -> o.getReservation().getReservationDate()),
            "reservationdate", Comparator.comparing(o -> o.getReservation().getReservationDate())
    );

    private final RestaurantOrderRepository repository;
    private final JsonSupport jsonSupport;

    public OrderServlet(RestaurantOrderRepository repository, JsonSupport jsonSupport) {
        this.repository = Objects.requireNonNull(repository, "RestaurantOrderRepository must not be null");
        this.jsonSupport = Objects.requireNonNull(jsonSupport, "JsonSupport must not be null");
    }

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        switch (req.getMethod()) {
            case "GET" -> doGet(req, resp);
            case "POST" -> doPost(req, resp);
            case "PUT" -> doPut(req, resp);
            case "DELETE" -> doDelete(req, resp);
            default -> throw new MethodNotAllowedException("HTTP-метод '" + req.getMethod() + "' не підтримується");
        }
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
            jsonSupport.write(resp, 200, stats);
            return;
        }

        if (segment != null) {
            String normalizedId = segment.toUpperCase(Locale.ROOT);
            RestaurantOrder order = repository.findByIdentity(normalizedId)
                    .orElseThrow(() -> new NotFoundException("Замовлення з ідентифікатором '" + segment + "' не знайдено"));
            jsonSupport.write(resp, 200, order);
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
        jsonSupport.write(resp, 200, items);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment != null) {
            throw new MethodNotAllowedException("Метод POST не дозволено для конкретного ресурсу");
        }

        RestaurantOrder order = jsonSupport.readValid(req, RestaurantOrder.class);
        repository.add(order);

        String encodedId = URLEncoder.encode(repository.identityOf(order), StandardCharsets.UTF_8);
        resp.setHeader("Location", req.getRequestURI() + "/" + encodedId);
        jsonSupport.write(resp, 201, order);
    }

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment == null) {
            throw new MethodNotAllowedException("Метод PUT потребує вказання ідентифікатора замовлення у шляху");
        }

        RestaurantOrder order = jsonSupport.readValid(req, RestaurantOrder.class);
        String bodyId = repository.identityOf(order);
        if (!segment.equalsIgnoreCase(bodyId)) {
            throw new BadRequestException(
                    "Ідентифікатор у шляху ('" + segment + "') не збігається з ідентифікатором у тілі запиту ('" + bodyId + "')"
            );
        }

        if (!repository.replace(order)) {
            throw new NotFoundException("Замовлення з ідентифікатором '" + segment + "' не знайдено");
        }
        jsonSupport.write(resp, 200, order);
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment == null) {
            throw new MethodNotAllowedException("Метод DELETE потребує вказання ідентифікатора замовлення у шляху");
        }

        boolean removed = repository.removeByIdentity(segment.toUpperCase(Locale.ROOT));
        if (!removed) {
            throw new NotFoundException("Замовлення з ідентифікатором '" + segment + "' не знайдено");
        }
        resp.setStatus(204);
    }

    private void validateQueryParams(HttpServletRequest req) {
        for (String paramName : req.getParameterMap().keySet()) {
            if (!ALLOWED_PARAMS.contains(paramName)) {
                throw new BadRequestException("Невідомий параметр запиту: '" + paramName + "'");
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
            if (customerName.isBlank()) {
                throw new BadRequestException("Параметр 'customerName' не може бути порожнім");
            }
            return repository.findByCustomerNameContaining(customerName);
        }

        return repository.findAll();
    }
    private ReservationStatus parseStatus(String statusParam) {
        if (statusParam.isBlank()) {
            throw new BadRequestException("Параметр 'status' не може бути порожнім");
        }
        try {
            return ReservationStatus.valueOf(statusParam.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Некоректний статус бронювання: '" + statusParam + "'");
        }
    }

    private double parseDouble(String value, String paramName) {
        try {
            double parsed = Double.parseDouble(value.trim());
            if (Double.isNaN(parsed) || Double.isInfinite(parsed) || parsed < 0) {
                throw new BadRequestException("Параметр '" + paramName + "' має бути >= 0");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new BadRequestException("Параметр '" + paramName + "' має бути числом");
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

        Comparator<RestaurantOrder> comparator = SORT_COMPARATORS.get(sortParam.trim().toLowerCase(Locale.ROOT));
        if (comparator == null) {
            throw new BadRequestException("Некоректне поле сортування: '" + sortParam + "'. Дозволено: orderId, totalAmount, discountAmount, date");
        }

        if (order == SortOrder.DESC) {
            comparator = comparator.reversed();
        }
        return items.stream().sorted(comparator).toList();
    }
}