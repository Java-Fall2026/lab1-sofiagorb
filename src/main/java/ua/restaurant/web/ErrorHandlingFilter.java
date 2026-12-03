package ua.restaurant.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.restaurant.exception.DuplicateIdentityException;
import ua.restaurant.exception.UnsupportedMediaTypeException;
import ua.restaurant.exception.ValidationException;

import java.io.IOException;
import java.util.NoSuchElementException;

public class ErrorHandlingFilter extends HttpFilter {

    private static final Logger log = LoggerFactory.getLogger(ErrorHandlingFilter.class);

    @Override
    protected void doFilter(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws IOException, ServletException {
        try {
            chain.doFilter(req, resp);
        } catch (ValidationException e) {
            log.warn("Validation failed for {} {}: {}", req.getMethod(), req.getRequestURI(), e.getMessage());
            ApiError error = ApiError.withViolations(
                    400,
                    "Bad Request",
                    e.getMessage(),
                    req.getRequestURI(),
                    e.getViolations()
            );
            JsonSupport.write(resp, 400, error);
        } catch (IllegalArgumentException e) {
            log.warn("Bad request for {} {}: {}", req.getMethod(), req.getRequestURI(), e.getMessage());
            ApiError error = ApiError.of(400, "Bad Request", e.getMessage(), req.getRequestURI());
            JsonSupport.write(resp, 400, error);
        } catch (NoSuchElementException e) {
            log.warn("Resource not found for {} {}: {}", req.getMethod(), req.getRequestURI(), e.getMessage());
            ApiError error = ApiError.of(404, "Not Found", e.getMessage(), req.getRequestURI());
            JsonSupport.write(resp, 404, error);
        } catch (MethodNotAllowedException e) {
            log.warn("Method not allowed for {} {}: {}", req.getMethod(), req.getRequestURI(), e.getMessage());
            ApiError error = ApiError.of(405, "Method Not Allowed", e.getMessage(), req.getRequestURI());
            JsonSupport.write(resp, 405, error);
        } catch (DuplicateIdentityException e) {
            log.warn("Conflict for {} {}: {}", req.getMethod(), req.getRequestURI(), e.getMessage());
            ApiError error = ApiError.of(409, "Conflict", e.getMessage(), req.getRequestURI());
            JsonSupport.write(resp, 409, error);
        } catch (UnsupportedMediaTypeException e) {
            log.warn("Unsupported media type for {} {}: {}", req.getMethod(), req.getRequestURI(), e.getMessage());
            ApiError error = ApiError.of(415, "Unsupported Media Type", e.getMessage(), req.getRequestURI());
            JsonSupport.write(resp, 415, error);
        } catch (Exception e) {
            log.error("Unhandled server error for {} {}", req.getMethod(), req.getRequestURI(), e);
            ApiError error = ApiError.of(500, "Internal Server Error", "Unexpected server error", req.getRequestURI());
            JsonSupport.write(resp, 500, error);
        }
    }
}