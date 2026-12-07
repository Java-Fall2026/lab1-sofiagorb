package ua.restaurant.web;

import jakarta.servlet.DispatcherType;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.eclipse.jetty.ee10.servlet.FilterHolder;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.restaurant.repository.CustomerRepository;
import ua.restaurant.repository.RestaurantOrderRepository;

import java.util.EnumSet;
import java.util.Objects;

public class ApiServer {

    private static final Logger log = LoggerFactory.getLogger(ApiServer.class);

    private final Server server;
    private final ServerConnector connector;
    private final ValidatorFactory validatorFactory;

    public ApiServer(
            int requestedPort,
            CustomerRepository customerRepository,
            RestaurantOrderRepository orderRepository
    ) {
        Objects.requireNonNull(customerRepository, "CustomerRepository must not be null");
        Objects.requireNonNull(orderRepository, "RestaurantOrderRepository must not be null");

        this.validatorFactory = Validation.buildDefaultValidatorFactory();
        JsonSupport jsonSupport = new JsonSupport(
                JsonSupport.createJsonMapper(),
                validatorFactory.getValidator()
        );

        this.server = new Server();
        this.connector = new ServerConnector(server);
        this.connector.setPort(requestedPort);
        this.server.addConnector(connector);

        ServletContextHandler context = new ServletContextHandler(ServletContextHandler.NO_SESSIONS);
        context.setContextPath("/");

        EnumSet<DispatcherType> dispatchers = EnumSet.of(DispatcherType.REQUEST);
        context.addFilter(new FilterHolder(new RequestLoggingFilter()), "/*", dispatchers);
        context.addFilter(new FilterHolder(new ErrorHandlingFilter(jsonSupport)), "/*", dispatchers);

        context.addServlet(new ServletHolder(new CustomerServlet(customerRepository, jsonSupport)), "/api/customers/*");
        context.addServlet(new ServletHolder(new OrderServlet(orderRepository, jsonSupport)), "/api/orders/*");
        context.addServlet(new ServletHolder(new FallbackServlet()), "/");

        this.server.setHandler(context);
    }

    public void start() {
        try {
            server.start();
            log.info("ApiServer started on http://localhost:{}", port());
        } catch (Exception e) {
            log.error("Failed to start ApiServer", e);
            throw new IllegalStateException("Failed to start ApiServer", e);
        }
    }

    public void stop() {
        try {
            server.stop();
            log.info("ApiServer stopped");
        } catch (Exception e) {
            log.error("Failed to stop ApiServer", e);
            throw new IllegalStateException("Failed to stop ApiServer", e);
        } finally {
            validatorFactory.close();
        }
    }

    public int port() {
        return connector.getLocalPort();
    }
}