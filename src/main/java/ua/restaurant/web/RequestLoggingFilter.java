package ua.restaurant.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

public class RequestLoggingFilter extends HttpFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    protected void doFilter(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws IOException, ServletException {
        long startNanos = System.nanoTime();
        String method = req.getMethod();
        String query = req.getQueryString();
        String path = query == null ? req.getRequestURI() : req.getRequestURI() + "?" + query;

        try {
            chain.doFilter(req, resp);
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            int status = resp.getStatus();
            if (status >= 500) {
                log.error("{} {} -> {} ({} ms)", method, path, status, durationMs);
            } else if (status >= 400) {
                log.warn("{} {} -> {} ({} ms)", method, path, status, durationMs);
            } else {
                log.info("{} {} -> {} ({} ms)", method, path, status, durationMs);
            }
        }
    }
}