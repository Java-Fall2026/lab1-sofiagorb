package ua.restaurant.web;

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
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

public class CustomerServlet extends HttpServlet {

    private static final Set<String> ALLOWED_PARAMS = Set.of(
            "name", "domain", "minPhone", "maxPhone", "sort", "order", "limit", "offset"
    );

    private final CustomerRepository repository;

    public CustomerServlet(CustomerRepository repository) {
        this.repository = Objects.requireNonNull(repository, "CustomerRepository must not be null");
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);

        if ("top-domains".equals(segment)) {
            int limit = ServletUtils.parseNonNegativeInt(req.getParameter("limit"), "limit", 5);
            List<String> topDomains = repository.findTopUniqueEmailDomains(limit);
            JsonSupport.write(resp, 200, topDomains);
            return;
        }

        if (segment != null) {
            Customer customer = repository.findByIdentity(segment)
                    .orElseThrow(() -> new NoSuchElementException("Customer not found: " + segment));
            JsonSupport.write(resp, 200, customer);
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

        JsonSupport.write(resp, 200, items);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment != null) {
            throw new MethodNotAllowedException("POST is not allowed on item path");
        }

        Customer customer = JsonSupport.readValid(req, Customer.class);
        repository.add(customer);

        String encodedId = URLEncoder.encode(repository.identityOf(customer), StandardCharsets.UTF_8);
        resp.setHeader("Location", req.getRequestURI() + "/" + encodedId);
        JsonSupport.write(resp, 201, customer);
    }

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment == null) {
            throw new MethodNotAllowedException("PUT requires customer phone in path");
        }

        Customer customer = JsonSupport.readValid(req, Customer.class);
        String bodyId = repository.identityOf(customer);
        if (!segment.equals(bodyId)) {
            throw new IllegalArgumentException(
                    "Path identity '" + segment + "' does not match body identity '" + bodyId + "'"
            );
        }

        Customer updated = repository.replace(customer);
        JsonSupport.write(resp, 200, updated);
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) {
        String segment = ServletUtils.extractPathSegment(req);
        if (segment == null) {
            throw new MethodNotAllowedException("DELETE requires customer phone in path");
        }
        boolean removed = repository.removeByIdentity(segment);
        if (!removed) {
            throw new NoSuchElementException("Customer not found: " + segment);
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

    private List<Customer> filterCustomers(String name, String domain, String minPhone, String maxPhone) {
        if (minPhone != null || maxPhone != null) {
            if (minPhone == null || maxPhone == null) {
                throw new IllegalArgumentException("Both 'minPhone' and 'maxPhone' must be provided together");
            }
            return repository.findByPhoneRange(minPhone, maxPhone);
        }
        if (name != null && domain != null) {
            return repository.findByNameAndEmailDomain(name, domain);
        }
        if (name != null) {
            return repository.findByNameContaining(name);
        }
        if (domain != null) {
            if (domain.isBlank()) {
                throw new IllegalArgumentException("Parameter 'domain' must not be blank");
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

        Comparator<Customer> comparator = switch (sortParam.trim().toLowerCase(Locale.ROOT)) {
            case "phone", "id" -> Comparator.comparing(Customer::phone);
            case "name" -> Comparator.comparing(Customer::name);
            case "email" -> Comparator.comparing(Customer::email);
            default -> throw new IllegalArgumentException(
                    "Invalid sort field: '" + sortParam + "'. Allowed: phone, name, email"
            );
        };

        if (order == SortOrder.DESC) {
            comparator = comparator.reversed();
        }
        return items.stream().sorted(comparator).toList();
    }
}