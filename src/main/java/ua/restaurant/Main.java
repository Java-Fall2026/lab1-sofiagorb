package ua.restaurant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.restaurant.loader.AppConfig;
import ua.restaurant.loader.DataLoader;
import ua.restaurant.loader.LoadResult;
import ua.restaurant.model.Customer;
import ua.restaurant.model.RestaurantOrder;
import ua.restaurant.repository.CustomerRepository;
import ua.restaurant.repository.RestaurantOrderRepository;
import ua.restaurant.storage.FileStorage;
import ua.restaurant.web.ApiServer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);
    private static final String CONFIG_RESOURCE = "app.properties";

    public static void main(String[] args) throws IOException {
        log.info("Starting Restaurant REST API application");

        AppConfig config = AppConfig.loadFromClasspath(CONFIG_RESOURCE);
        int port = config.getInt(AppConfig.KEY_SERVER_PORT, 8080);
        Path customersPath = config.getRequiredPath(AppConfig.KEY_CUSTOMERS_FILE);
        Path ordersPath = config.getRequiredPath(AppConfig.KEY_ORDERS_FILE);
        Path outputCustomersPath = config.getRequiredPath(AppConfig.KEY_OUTPUT_CUSTOMERS_FILE);
        Path outputOrdersPath = config.getRequiredPath(AppConfig.KEY_OUTPUT_ORDERS_FILE);

        CustomerRepository customerRepo = new CustomerRepository();
        RestaurantOrderRepository orderRepo = new RestaurantOrderRepository();

        FileStorage<Customer> customerStorage = new FileStorage<>(Customer.class);
        FileStorage<RestaurantOrder> orderStorage = new FileStorage<>(RestaurantOrder.class);

        DataLoader<Customer> customerLoader = new DataLoader<>(customerStorage);
        DataLoader<RestaurantOrder> orderLoader = new DataLoader<>(orderStorage);

        LoadResult customersResult = customerLoader.loadInto(customersPath, customerRepo);
        printLoadSummary(customersResult);

        LoadResult ordersResult = orderLoader.loadInto(ordersPath, orderRepo);
        printLoadSummary(ordersResult);

        ApiServer server = new ApiServer(port, customerRepo, orderRepo);
        AtomicBoolean savedOnShutdown = new AtomicBoolean(false);

        Runnable saveAll = () -> {
            if (savedOnShutdown.compareAndSet(false, true)) {
                try {
                    customerStorage.save(outputCustomersPath, customerRepo.findAll());
                    orderStorage.save(outputOrdersPath, orderRepo.findAll());
                    log.info("Saved repositories to '{}' and '{}'", outputCustomersPath, outputOrdersPath);
                } catch (IOException e) {
                    log.error("Failed to save repositories on shutdown", e);
                }
            }
        };

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop();
            saveAll.run();
        }));

        server.start();
        String baseUrl = "http://localhost:" + server.port();
        System.out.println("Сервер запущено за адресою: " + baseUrl);
        System.out.println("Ендпоінти: " + baseUrl + "/api/customers та " + baseUrl + "/api/orders");
        System.out.println("Натисніть Enter для зупинки сервера та збереження даних...");

        System.in.read();
        server.stop();
        saveAll.run();
        log.info("Application shut down cleanly");
    }

    private static void printLoadSummary(LoadResult result) {
        System.out.printf("Джерело: %s | Прочитано: %d | Додано: %d | Відкинуто: %d%n",
                result.source(), result.totalRead(), result.addedCount(), result.rejectedCount());
        if (!result.rejected().isEmpty()) {
            for (LoadResult.RejectedRecord rejected : result.rejected()) {
                System.out.println("  - " + rejected);
            }
        }
    }
}