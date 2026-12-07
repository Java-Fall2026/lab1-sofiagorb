package ua.restaurant.web;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.restaurant.exception.DuplicateIdentityException;
import ua.restaurant.exception.UnsupportedMediaTypeException;
import ua.restaurant.exception.ValidationException;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

public class ErrorHandlingFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(ErrorHandlingFilter.class);

    private final JsonSupport jsonSupport;

    public ErrorHandlingFilter(JsonSupport jsonSupport) {
        this.jsonSupport = Objects.requireNonNull(jsonSupport, "JsonSupport must not be null");
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        String path = req.getRequestURI();

        try {
            chain.doFilter(request, response);
        } catch (ValidationException e) {
            List<ApiError.Violation> violations = e.getViolations().stream()
                    .map(v -> new ApiError.Violation(v.field(), v.message()))
                    .toList();
            ApiError error = ApiError.withViolations(
                    400,
                    "Bad Request",
                    "Помилка валідації вхідних даних",
                    path,
                    violations
            );
            jsonSupport.write(resp, 400, error);
        } catch (BadRequestException e) {
            ApiError error = ApiError.of(400, "Bad Request", e.getMessage(), path);
            jsonSupport.write(resp, 400, error);
        } catch (NotFoundException e) {
            ApiError error = ApiError.of(404, "Not Found", e.getMessage(), path);
            jsonSupport.write(resp, 404, error);
        } catch (MethodNotAllowedException e) {
            ApiError error = ApiError.of(405, "Method Not Allowed", e.getMessage(), path);
            jsonSupport.write(resp, 405, error);
        } catch (DuplicateIdentityException e) {
            ApiError error = ApiError.of(409, "Conflict", "Сутність із таким ідентифікатором вже існує", path);
            jsonSupport.write(resp, 409, error);
        } catch (UnsupportedMediaTypeException e) {
            ApiError error = ApiError.of(415, "Unsupported Media Type", "Непідтримуваний формат запиту (очікується application/json)", path);
            jsonSupport.write(resp, 415, error);
        } catch (Throwable t) {
            log.error("Unhandled error while processing {} {}", req.getMethod(), path, t);
            ApiError error = ApiError.of(500, "Internal Server Error", "Внутрішня помилка сервера", path);
            jsonSupport.write(resp, 500, error);
        }
    }
}