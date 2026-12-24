package com.example.project;

import com.example.project.service.OrderService;
import jakarta.persistence.EntityManager;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestConfig.class)
@AutoConfigureMockMvc
class CartOrderApiTest {
    @Autowired
    private com.example.project.warehouse.Warehouse warehouse;

    @Test
    void kafkaDeliversBothActionsAndDuplicateIsHarmless() throws Exception {
        long product = createProduct("Kafka pears");
        addStock(product, "Central", "5");
        long cart = createCart(702);
        addItem(cart, product, "2");
        long id = orders.checkout(cart).id();
        org.awaitility.Awaitility.await().atMost(30, TimeUnit.SECONDS).untilAsserted(() ->
                assertThat(warehouse.history(id)).extracting(t -> t.action()).containsExactly("PICK"));
        var first = warehouse.history(id).getFirst();
        orders.cancelOrder(id);
        org.awaitility.Awaitility.await().atMost(30, TimeUnit.SECONDS).untilAsserted(() ->
                assertThat(warehouse.history(id)).extracting(t -> t.action()).containsExactly("PICK","CANCEL"));
        warehouse.consume("""
                {"eventId":%d,"orderId":%d,"status":"CREATED"}
                """.formatted(first.eventId(), id));
        assertThat(warehouse.history(id)).hasSize(2);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OrderService orders;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void checksOutAcrossWarehousesAndRestoresExactQuantitiesOnCancellation() throws Exception {
        long product = createProduct("Pears");
        addStock(product, "Central", "2");
        addStock(product, "North", "3");
        long cart = createCart(101);

        long item = responseId(addItem(cart, product, "1.25"));
        assertThat(responseId(addItem(cart, product, "2"))).isEqualTo(item);
        mockMvc.perform(get("/api/carts/{id}", cart))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].quantity").value(3.25))
                .andExpect(jsonPath("$.totalPrice").value(8.125));

        mockMvc.perform(put("/api/carts/{id}/items/{itemId}", cart, item)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\": 5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(5));

        MvcResult created = mockMvc.perform(post("/api/carts/{id}/checkout", cart))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.totalPrice").value(12.5))
                .andReturn();
        long order = responseId(created);
        assertThat(created.getResponse().getHeader("Location")).endsWith("/api/orders/" + order);
        assertStock(product, 0, 0);

        mockMvc.perform(post("/api/carts/{id}/checkout", cart)).andExpect(status().isConflict());
        mockMvc.perform(delete("/api/carts/{id}/items/{itemId}", cart, item)).andExpect(status().isConflict());
        mockMvc.perform(delete("/api/products/{id}", product)).andExpect(status().isConflict());

        mockMvc.perform(put("/api/products/{id}", product)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("Pears", "10.00")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/carts/{id}", cart))
                .andExpect(jsonPath("$.status").value("CHECKED_OUT"))
                .andExpect(jsonPath("$.totalPrice").value(12.5));

        mockMvc.perform(patch("/api/orders/{id}/cancel", order))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(patch("/api/orders/{id}/cancel", order)).andExpect(status().isConflict());
        assertStock(product, 2, 3);

        mockMvc.perform(get("/api/orders/{id}", order))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPrice").value(12.5));
        mockMvc.perform(get("/api/orders").param("customerId", "101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value((int) order));
        mockMvc.perform(get("/api/orders").param("customerId", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void failedCheckoutLeavesStockAndCartIntact() throws Exception {
        long inStock = createProduct("Apples");
        long outOfStock = createProduct("Peaches");
        addStock(inStock, "Central", "3");
        long cart = createCart(102);

        mockMvc.perform(post("/api/carts/{id}/checkout", cart)).andExpect(status().isConflict());
        addItem(cart, inStock, "2");
        long unavailableItem = responseId(addItem(cart, outOfStock, "1"));

        mockMvc.perform(post("/api/carts/{id}/checkout", cart)).andExpect(status().isConflict());
        mockMvc.perform(get("/api/products/{id}/inventory", inStock))
                .andExpect(jsonPath("$[0].quantity").value(3));
        mockMvc.perform(get("/api/carts/{id}", cart))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        long otherCart = createCart(102);
        mockMvc.perform(delete("/api/carts/{id}/items/{itemId}", otherCart, unavailableItem))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/carts/{id}/items/{itemId}", cart, unavailableItem))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/carts/{id}/checkout", cart)).andExpect(status().isCreated());
    }

    @Test
    void validatesRequestBodiesAndRequiresExistingProducts() throws Exception {
        mockMvc.perform(post("/api/carts").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        long cart = createCart(103);

        mockMvc.perform(post("/api/carts/{id}/items", cart)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\": 999999, \"quantity\": 1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/carts/{id}/items", cart)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\": 999999, \"quantity\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.quantity").exists());

        long item = responseId(addItem(cart, createProduct("Oranges"), "1"));
        mockMvc.perform(put("/api/carts/{id}/items/{itemId}", cart, item)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\": -1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void concurrentCheckoutsCannotSpendTheSameStock() throws Exception {
        long product = createProduct("Plums");
        addStock(product, "Central", "1");
        long first = createCart(104);
        long second = createCart(105);
        addItem(first, product, "1");
        addItem(second, product, "1");

        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResult = executor.submit(() -> checkoutStatus(first, start));
            var secondResult = executor.submit(() -> checkoutStatus(second, start));
            start.countDown();
            assertThat(new Integer[]{firstResult.get(5, TimeUnit.SECONDS), secondResult.get(5, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(201, 409);
        }
        mockMvc.perform(get("/api/products/{id}/inventory", product))
                .andExpect(jsonPath("$[0].quantity").value(0));
    }

    private int checkoutStatus(long cart, CountDownLatch start) throws Exception {
        start.await();
        return mockMvc.perform(post("/api/carts/{id}/checkout", cart)).andReturn().getResponse().getStatus();
    }

    private long createCart(long customerId) throws Exception {
        return responseId(mockMvc.perform(post("/api/carts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": %d}".formatted(customerId)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn());
    }

    private long createProduct(String name) throws Exception {
        return responseId(mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody(name, "2.50")))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private String productBody(String name, String price) {
        return "{\"name\": \"%s\", \"category\": \"Fruit\", \"unit\": \"kg\", \"price\": %s}"
                .formatted(name, price);
    }

    private void addStock(long product, String warehouse, String quantity) throws Exception {
        mockMvc.perform(post("/api/products/{id}/inventory/add", product)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"warehouse\": \"%s\", \"quantity\": %s}".formatted(warehouse, quantity)))
                .andExpect(status().isOk());
    }

    private MvcResult addItem(long cart, long product, String quantity) throws Exception {
        return mockMvc.perform(post("/api/carts/{id}/items", cart)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\": %d, \"quantity\": %s}".formatted(product, quantity)))
                .andExpect(status().isOk())
                .andReturn();
    }

    private long responseId(MvcResult result) throws Exception {
        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return response.required("id").asLong();
    }

    private void assertStock(long product, int central, int north) throws Exception {
        mockMvc.perform(get("/api/products/{id}/inventory", product))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].warehouse").value("Central"))
                .andExpect(jsonPath("$[0].quantity").value(central))
                .andExpect(jsonPath("$[1].warehouse").value("North"))
                .andExpect(jsonPath("$[1].quantity").value(north));
    }

    @Test
    void rollsBackFlushedCheckoutAfterFailure() throws Exception {
        long product = createProduct("Limes");
        addStock(product, "Central", "3");
        long cart = createCart(106);
        addItem(cart, product, "1.1254");

        var tx = new TransactionTemplate(transactions);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            var order = orders.checkout(cart);
            entityManager.flush();
            assertThat(jdbc.queryForObject("select quantity from inventory_items where product_id = ?",
                    BigDecimal.class, product)).isEqualByComparingTo("1.8746");
            assertThat(jdbc.queryForObject("""
                    select a.quantity from order_stock_allocations a
                    join grocery_orders o on o.id = a.order_id
                    join inventory_items i on i.id = a.inventory_id
                    where o.cart_id = ? and i.product_id = ? and o.id = ?
                    """, BigDecimal.class, cart, product, order.id())).isEqualByComparingTo("1.1254");
            throw new IllegalStateException("failure after flush");
        })).isInstanceOf(IllegalStateException.class).hasMessage("failure after flush");

        assertThat(jdbc.queryForObject("select count(*) from grocery_orders where cart_id = ?",
                Long.class, cart)).isZero();
        assertThat(jdbc.queryForObject("select unit_price from cart_items where cart_id = ?",
                BigDecimal.class, cart)).isNull();
        mockMvc.perform(get("/api/carts/{id}", cart)).andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(get("/api/products/{id}/inventory", product))
                .andExpect(jsonPath("$[0].quantity").value(3));
    }

    @Test
    void concurrentCheckoutOfOneCartAndCancellationApplyOnlyOnce() throws Exception {
        long product = createProduct("Dates");
        addStock(product, "North", "3");
        addStock(product, "Central", "1");
        long cart = createCart(107);
        addItem(cart, product, "2");
        assertRace(() -> mockMvc.perform(post("/api/carts/{id}/checkout", cart))
                .andReturn().getResponse().getStatus(), 201);
        assertStock(product, 0, 2);
        var history = orders.getCustomerOrders(107L);
        assertThat(history).hasSize(1);
        long order = history.getFirst().id();
        assertRace(() -> mockMvc.perform(patch("/api/orders/{id}/cancel", order))
                .andReturn().getResponse().getStatus(), 200);
        assertStock(product, 1, 3);
        mockMvc.perform(get("/api/orders/{id}", order)).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void oppositeItemOrderDoesNotDeadlockOrOversell() throws Exception {
        long apples = createProduct("Red apples");
        long pears = createProduct("Green pears");
        addStock(apples, "Central", "2");
        addStock(pears, "Central", "1");
        long first = createCart(110);
        long second = createCart(111);
        addItem(first, apples, "1");
        addItem(first, pears, "1");
        addItem(second, pears, "1");
        addItem(second, apples, "1");

        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> checkoutStatus(first, start));
            var b = pool.submit(() -> checkoutStatus(second, start));
            start.countDown();
            assertThat(new Integer[]{a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(201, 409);
        }
        mockMvc.perform(get("/api/products/{id}/inventory", apples))
                .andExpect(jsonPath("$[0].quantity").value(1));
        mockMvc.perform(get("/api/products/{id}/inventory", pears))
                .andExpect(jsonPath("$[0].quantity").value(0));
    }

    private void assertRace(Callable<Integer> operation, int success) throws Exception {
        var ready = new CountDownLatch(2);
        Callable<Integer> task = () -> {
            ready.countDown();
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            return operation.call();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(task);
            var second = pool.submit(task);
            assertThat(new Integer[]{first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(success, 409);
        }
    }

    @Test
    void deletionPreservesCheckoutPriceButClearsActiveCartPrice() throws Exception {
        long product = createProduct("Kiwis");
        addStock(product, "West", "1");
        long paid = createCart(108);
        long active = createCart(109);
        addItem(paid, product, "1");
        addItem(active, product, "1");
        long order = orders.checkout(paid).id();
        orders.cancelOrder(order);
        mockMvc.perform(post("/api/products/{id}/inventory/remove", product)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouse":"WEST","quantity":1}
                                """)).andExpect(status().isOk());
        mockMvc.perform(delete("/api/products/{id}", product)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/carts/{id}", paid))
                .andExpect(jsonPath("$.items[0].unitPrice").value(2.5))
                .andExpect(jsonPath("$.totalPrice").value(2.5));
        mockMvc.perform(get("/api/carts/{id}", active))
                .andExpect(jsonPath("$.items[0].unitPrice").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.totalPrice").value(0));
        mockMvc.perform(post("/api/carts/{id}/checkout", active)).andExpect(status().isNotFound());
    }
}
