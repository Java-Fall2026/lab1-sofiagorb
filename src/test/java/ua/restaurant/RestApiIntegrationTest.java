package ua.restaurant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ua.restaurant.model.Customer;
import ua.restaurant.model.Reservation;
import ua.restaurant.model.ReservationStatus;
import ua.restaurant.model.RestaurantOrder;
import ua.restaurant.model.RestaurantTable;
import ua.restaurant.model.TableZone;
import ua.restaurant.repository.CustomerRepository;
import ua.restaurant.repository.RestaurantOrderRepository;
import ua.restaurant.web.ApiServer;
import ua.restaurant.web.JsonSupport;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestApiIntegrationTest {

    private CustomerRepository customerRepo;
    private RestaurantOrderRepository orderRepo;
    private ApiServer server;
    private HttpClient client;
    private ObjectMapper mapper;
    private String baseUrl;

    @BeforeEach
    void setUp() {
        customerRepo = new CustomerRepository();
        orderRepo = new RestaurantOrderRepository();
        mapper = JsonSupport.createJsonMapper();

        Customer c1 = Customer.of("+380501111111", "Анна Коваль", "anna@gmail.com");
        Customer c2 = Customer.of("+380502222222", "Богдан Шевченко", "bohdan@ukr.net");
        customerRepo.add(c1);
        customerRepo.add(c2);

        RestaurantTable table1 = new RestaurantTable(1, 4, TableZone.MAIN_HALL);
        Reservation r1 = new Reservation(
                c1,
                table1,
                LocalDate.of(2026, 12, 10),
                LocalTime.of(18, 0),
                LocalTime.of(20, 0),
                2,
                ReservationStatus.CONFIRMED
        );
        orderRepo.add(RestaurantOrder.of("ORD-101", r1, 1200.0, 100.0));

        server = new ApiServer(0, customerRepo, orderRepo);
        server.start();
        baseUrl = "http://localhost:" + server.port();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void getCustomersReturnsCollection() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                .GET()
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, resp.statusCode());
        assertTrue(resp.headers().firstValue("Content-Type").orElse("").contains("application/json"));

        JsonNode array = mapper.readTree(resp.body());
        assertTrue(array.isArray());
        assertEquals(2, array.size());
    }

    @Test
    void postGetPutDeleteCustomerCrudFlow() throws Exception {
        String newJson = """
                {
                  "phone": "+380503333333",
                  "name": "Олена Сидоренко",
                  "email": "olena@gmail.com"
                }
                """;

        HttpRequest postReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
        .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(newJson, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> postResp = client.send(postReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(201, postResp.statusCode());
        String location = postResp.headers().firstValue("Location").orElse(null);
        assertNotNull(location);

        HttpRequest getReq = HttpRequest.newBuilder(URI.create(baseUrl + location))
                .GET()
                .build();
        HttpResponse<String> getResp = client.send(getReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, getResp.statusCode());
        assertTrue("Олена Сидоренко".equalsIgnoreCase(mapper.readTree(getResp.body()).get("name").asText()));

        String updateJson = """
                {
                  "phone": "+380503333333",
                  "name": "Олена Мельник",
                  "email": "olena.melnyk@gmail.com"
                }
                """;
        HttpRequest putReq = HttpRequest.newBuilder(URI.create(baseUrl + location))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(updateJson, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> putResp = client.send(putReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, putResp.statusCode());
        assertTrue("Олена Мельник".equalsIgnoreCase(mapper.readTree(putResp.body()).get("name").asText()));

        HttpRequest deleteReq = HttpRequest.newBuilder(URI.create(baseUrl + location))
                .DELETE()
                .build();
        HttpResponse<String> deleteResp = client.send(deleteReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(204, deleteResp.statusCode());

        HttpResponse<String> afterDeleteResp = client.send(getReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(404, afterDeleteResp.statusCode());
    }

    @Test
    void cyrillicTextIsPreservedThroughPostAndGet() throws Exception {
        String payload = """
                {
                  "phone": "+380504444444",
                  "name": "Софія Мельник",
                  "email": "sofia@gmail.com"
                }
                """;

        HttpRequest postReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> postResp = client.send(postReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(201, postResp.statusCode());
        String location = postResp.headers().firstValue("Location").orElseThrow();

        HttpRequest getReq = HttpRequest.newBuilder(URI.create(baseUrl + location))
                .GET()
                .build();
        HttpResponse<String> getResp = client.send(getReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, getResp.statusCode());
        assertTrue(getResp.headers().firstValue("Content-Type").orElse("").contains("application/json"));

        String actualName = mapper.readTree(getResp.body()).get("name").asText();
        assertTrue("Софія Мельник".equalsIgnoreCase(actualName));
        assertFalse(actualName.contains("?"));
    }

    @Test
    void unknownPathReturns404InApiErrorFormat() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/unknown"))
                .GET()
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(404, resp.statusCode());
        assertTrue(resp.headers().firstValue("Content-Type").orElse("").contains("application/json"));
        JsonNode error = mapper.readTree(resp.body());
        assertEquals(404, error.get("status").asInt());
        assertEquals("Not Found", error.get("error").asText());
        assertEquals("/api/unknown", error.get("path").asText());
        assertNotNull(error.get("message"));
        assertFalse(error.has("timestamp"));
    }

    @Test
    void unsupportedHttpMethodReturns405InApiErrorFormat() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{}"))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(405, resp.statusCode());
        JsonNode error = mapper.readTree(resp.body());
        assertEquals(405, error.get("status").asInt());
        assertEquals("Method Not Allowed", error.get("error").asText());
    }

    @Test
    void postInvalidCustomerReturns400WithAllViolations() throws Exception {
        String invalidJson = """
                {
                  "phone": "12345",
                  "name": "А",
                  "email": "not-an-email"
                }
                """;

        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(invalidJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());

        JsonNode error = mapper.readTree(resp.body());
        assertEquals(400, error.get("status").asInt());
        assertEquals(3, error.get("violations").size());
        assertFalse(error.has("timestamp"));
    }

    @Test
    void postOrderWithInvalidDiscountTriggersCustomValidatorAndReturns400() throws Exception {
        String invalidOrderJson = """
                {
                  "orderId": "ORD-777",
                  "reservation": {
                    "customer": {
                      "phone": "+380501111111",
                      "name": "Анна Коваль",
                      "email": "anna@gmail.com"
                    },
                    "table": {
                      "number": 2,
                      "capacity": 4,
                      "zone": "VIP"
                    },
                    "reservationDate": "2026-12-15",
                    "startTime": "19:00:00",
                    "endTime": "21:00:00",
                    "guestCount": 2,
                    "status": "CONFIRMED"
                  },
                  "totalAmount": 500.0,
                  "discountAmount": 600.0
                }
                """;

        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/orders"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(invalidOrderJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());
        JsonNode error = mapper.readTree(resp.body());
        assertEquals(400, error.get("status").asInt());
        assertEquals("Bad Request", error.get("error").asText());
        assertFalse(error.has("timestamp"));
    }

    @Test
    void postDuplicateIdentityReturns409() throws Exception {
        String duplicateJson = """
                {
                  "phone": "+380501111111",
                  "name": "Дублікат Клієнта",
                  "email": "dup@gmail.com"
                }
                """;
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(duplicateJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(409, resp.statusCode());
    }

    @Test
    void postMalformedJsonReturns400() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{broken-json", StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());
    }

    @Test
    void postWrongContentTypeReturns415() throws Exception {
        String validJson = """
                {
                  "phone": "+380509999999",
                  "name": "Іван Франко",
                  "email": "ivan@gmail.com"
                }
                """;

        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString(validJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(415, resp.statusCode());
    }

    @Test
    void deleteCollectionWithoutIdReturns405() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                .DELETE()
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(405, resp.statusCode());
    }

    @Test
    void putMismatchedIdentityReturns400() throws Exception {
        String json = """
                {
                  "phone": "+380502222222",
                  "name": "Інший Телефон",
                  "email": "other@gmail.com"
                }
                """;

        String encodedPath = URLEncoder.encode("+380501111111", StandardCharsets.UTF_8);
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers/" + encodedPath))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());
    }

    @Test
    void getNotFoundReturns404() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/orders/ORD-99999"))
                .GET()
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(404, resp.statusCode());
    }

    @Test
    void sortingFilteringAndPaginationWorkCorrectly() throws Exception {
        HttpRequest sortedReq = HttpRequest.newBuilder(
                        URI.create(baseUrl + "/api/customers?sort=name&order=DESC&limit=1&offset=0"))
                .GET()
                .build();
        HttpResponse<String> sortedResp = client.send(sortedReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, sortedResp.statusCode());
        JsonNode list = mapper.readTree(sortedResp.body());
        assertEquals(1, list.size());
        assertTrue("Богдан Шевченко".equalsIgnoreCase(list.get(0).get("name").asText()));
        String cyrillicQuery = URLEncoder.encode("Анна", StandardCharsets.UTF_8);
        HttpRequest filterReq = HttpRequest.newBuilder(
                        URI.create(baseUrl + "/api/customers?name=" + cyrillicQuery))
                .GET()
                .build();
        HttpResponse<String> filterResp = client.send(filterReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, filterResp.statusCode());
        JsonNode filtered = mapper.readTree(filterResp.body());
        assertEquals(1, filtered.size());
        assertTrue("Анна Коваль".equalsIgnoreCase(filtered.get(0).get("name").asText()));
    }

    @Test
    void invalidQueryParamReturns400() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers?sort=unknownField"))
                .GET()
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());
    }

    @Test
    void aggregationEndpointReturnsOrderStats() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/orders/stats"))
                .GET()
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, resp.statusCode());
        JsonNode stats = mapper.readTree(resp.body());
        assertEquals(1, stats.get("totalOrders").asInt());
        assertEquals(1200.0, stats.get("totalRevenue").asDouble());
    }

    @Test
    void concurrentPostWithSameIdentityProducesOne201AndOne409() throws Exception {
        String payload = """
                {
                  "phone": "+380508888888",
                  "name": "Тарас Шевченко",
                  "email": "taras@kobzar.ua"
                }
                """;

        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        Callable<Integer> task = () -> {
            readyLatch.countDown();
            startLatch.await();
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/customers"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return resp.statusCode();
        };

        try {
            Future<Integer> f1 = executor.submit(task);
            Future<Integer> f2 = executor.submit(task);
            readyLatch.await();
            startLatch.countDown();

            List<Integer> statuses = List.of(f1.get(), f2.get());
            assertTrue(statuses.contains(201));
            assertTrue(statuses.contains(409));
        } finally {
            executor.shutdownNow();
        }
    }
}