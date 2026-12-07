package ua.restaurant.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.restaurant.model.Customer;
import ua.restaurant.repository.CustomerRepository;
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

public class CustomerServlet extends HttpServlet {

    private static final Set<String> ALLOWED_PARAMS = Set.of(
            "name", "domain", "minPhone", "maxPhone", "sort", "order", "limit", "offset"
    );

    private static final Map<String, Comparator<Customer>> SORT_COMPARATORS = Map.of(
            "phone", Comparator.comparing(Customer::phone),
            "id", Comparator.comparing(Customer::phone),
            "name", Comparator.comparing(Customer::name),
            "email", Comparator.comparing(Customer::email)
    );

    private final CustomerRepository repository;
    private final JsonSupport jsonSupport;

    public CustomerServlet(CustomerRepository repository, JsonSupport jsonSupport) {
        this.repository = Objects.requireNonNull(repository, "CustomerRepository must not be null");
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

        if ("top-domains".equals(segment)) {
            int limit = ServletUtils.parseNonNegativeInt(req.getParameter("limit"), "limit", 5);
            List<String> topDomains = repository.findTopUniqueEmailDomains(limit);
            jsonSupport.write(resp, 200, topDomains);
            return;
        }

        if (segment != null) {
            Customer customer = repository.findByIdentity(segment)
                    .orElseThrow(() -> new NotFoundException("Клієнта з номером '" + segment + "' не знайдено"));
            jsonSupport.write(resp, 200, customer);
            return;
        }

        validateQueryParams(req);

        String name = req.getParameter("name");
        String domain = req.getParameter("domain");
        String minPhone = req.getParameter("minPhone");
        String maxPhone = req.getParameter("maxPhone");

        List<Customer> items = filterCustomers(name, domain, minPhone, maxPhone);
        items = sortCustomers(items, req.getParameter("sort"), req.getParameter("order"));
        items = ServletUtils.paginate(items, req.getParameter("limit"), req.getParameter("offset"));

        jsonSupport.write(resp, 200, items);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment != null) {
            throw new MethodNotAllowedException("Метод POST не дозволено для конкретного ресурсу");
        }

        Customer customer = jsonSupport.readValid(req, Customer.class);
        repository.add(customer);

        String encodedId = URLEncoder.encode(repository.identityOf(customer), StandardCharsets.UTF_8);
        resp.setHeader("Location", req.getRequestURI() + "/" + encodedId);
        jsonSupport.write(resp, 201, customer);
    }
    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment == null) {
            throw new MethodNotAllowedException("Метод PUT потребує вказання телефону клієнта у шляху");
        }

        Customer customer = jsonSupport.readValid(req, Customer.class);
        String bodyId = repository.identityOf(customer);
        if (!segment.equals(bodyId)) {
            throw new BadRequestException(
                    "Ідентифікатор у шляху ('" + segment + "') не збігається з ідентифікатором у тілі запиту ('" + bodyId + "')"
            );
        }

        if (!repository.replace(customer)) {
            throw new NotFoundException("Клієнта з номером '" + segment + "' не знайдено");
        }
        jsonSupport.write(resp, 200, customer);
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment == null) {
            throw new MethodNotAllowedException("Метод DELETE потребує вказання телефону клієнта у шляху");
        }
        boolean removed = repository.removeByIdentity(segment);
        if (!removed) {
            throw new NotFoundException("Клієнта з номером '" + segment + "' не знайдено");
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

    private List<Customer> filterCustomers(String name, String domain, String minPhone, String maxPhone) {
        if (minPhone != null || maxPhone != null) {
            if (minPhone == null || maxPhone == null) {
                throw new BadRequestException("Параметри 'minPhone' та 'maxPhone' мають передаватися разом");
            }
            if (minPhone.isBlank() || maxPhone.isBlank()) {
                throw new BadRequestException("Параметри 'minPhone' та 'maxPhone' не можуть бути порожніми");
            }
            return repository.findByPhoneRange(minPhone, maxPhone);
        }
        if (name != null && domain != null) {
            if (name.isBlank() || domain.isBlank()) {
                throw new BadRequestException("Параметри 'name' та 'domain' не можуть бути порожніми");
            }
            return repository.findByNameAndEmailDomain(name, domain);
        }
        if (name != null) {
            if (name.isBlank()) {
                throw new BadRequestException("Параметр 'name' не може бути порожнім");
            }
            return repository.findByNameContaining(name);
        }
        if (domain != null) {
            if (domain.isBlank()) {
                throw new BadRequestException("Параметр 'domain' не може бути порожнім");
            }
            String normalizedDomain = domain.trim().toLowerCase(Locale.ROOT);
            return repository.stream()
                    .filter(c -> c.email().toLowerCase(Locale.ROOT).endsWith(normalizedDomain))
                    .toList();
        }
        return repository.findAll();
    }

    private List<Customer> sortCustomers(List<Customer> items, String sortParam, String orderParam) {
        SortOrder order = ServletUtils.parseSortOrder(orderParam);
        if (sortParam == null || sortParam.isBlank()) {
            if (orderParam != null && !orderParam.isBlank()) {
                return repository.findAllSortedByIdentity(order);
            }
            return items;
        }

        Comparator<Customer> comparator = SORT_COMPARATORS.get(sortParam.trim().toLowerCase(Locale.ROOT));
        if (comparator == null) {
            throw new BadRequestException("Некоректне поле сортування: '" + sortParam + "'. Дозволено: phone, name, email");
        }
        if (order == SortOrder.DESC) {
            comparator = comparator.reversed();
        }
        return items.stream().sorted(comparator).toList();
    }
}