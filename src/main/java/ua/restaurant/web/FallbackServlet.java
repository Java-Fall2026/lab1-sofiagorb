package ua.restaurant.web;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class FallbackServlet extends HttpServlet {

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) {
        throw new NotFoundException("Ресурс за шляхом '" + req.getRequestURI() + "' не знайдено");
    }
}