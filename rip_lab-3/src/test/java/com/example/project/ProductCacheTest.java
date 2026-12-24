package com.example.project;

import com.example.project.dto.request.AddCartItemRequest;
import com.example.project.dto.request.CreateCartRequest;
import com.example.project.dto.request.CreateProductRequest;
import com.example.project.dto.request.StockChangeRequest;
import com.example.project.dto.request.UpdateProductRequest;
import com.example.project.dto.response.ProductResponse;
import com.example.project.repository.ProductRepository;
import com.example.project.service.CartService;
import com.example.project.service.InventoryService;
import com.example.project.service.OrderService;
import com.example.project.service.ProductService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.Advised;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.interceptor.CacheInterceptor;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "grocery.cache.prefix=grocery:lab3:")
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ProductCacheTest {
    private static final String ALL = "grocery:lab3:products::all";
    private static final String FRUIT = "grocery:lab3:products::category:fruit";
    private static final CreateProductRequest APPLE =
            new CreateProductRequest("Apple", null, "Fruit", "kg", new BigDecimal("2.50"));
    private static final UpdateProductRequest JUICE =
            new UpdateProductRequest("Juice", null, "Drinks", "l", new BigDecimal("3.45"));

    @Autowired
    private ProductService products;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private EntityManager entityManager;
    @MockitoSpyBean
    private ProductRepository repository;

    private Long id;
    private String card;

    @BeforeEach
    void createProduct() {
        id = products.createProduct(APPLE).id();
        card = "grocery:lab3:product::" + id;
    }

    @Test
    void secondHttpGetUsesJsonCardWithoutAnotherRepositoryRead() throws Exception {
        assertThat(redis.hasKey(card)).isFalse();
        mvc.perform(get("/api/products/{id}", id)).andExpect(status().isOk());
        assertThat(redis.type(card)).isEqualTo(DataType.STRING);
        assertThat(redis.getExpire(card)).isBetween(590L, 600L);
        var cached = mapper.readValue(redis.opsForValue().get(card), ProductResponse.class);
        assertThat(cached.id()).isEqualTo(id);
        assertThat(cached.price()).isEqualTo(new BigDecimal("2.50"));
        mvc.perform(get("/api/products/{id}", id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.price").value(2.5));
        verify(repository).findByIdAndDeletedFalse(id);
    }

    @Test
    void listsShareNormalizedKeysAndKeepTypedPrices() {
        var all = products.getAllProducts(null);
        assertThat(products.getAllProducts("  ")).isEqualTo(all);
        var fruit = products.getAllProducts(" Fruit ");
        assertThat(products.getAllProducts("fruit")).isEqualTo(fruit);
        assertThat(products.getAllProducts("FRUIT")).extracting(ProductResponse::price)
                .contains(new BigDecimal("2.50"));
        assertThat(products.getAllProducts("all")).isEmpty();
        assertThat(redis.hasKey("grocery:lab3:products::category:all")).isTrue();
        assertThat(redis.getExpire(ALL)).isBetween(110L, 120L);
        assertThat(redis.getExpire(FRUIT)).isBetween(110L, 120L);
        assertThat(redis.opsForValue().get(FRUIT)).startsWith("[");
        verify(repository).findByDeletedFalseOrderById();
        verify(repository).findByCategory("Fruit");
        verify(repository, org.mockito.Mockito.never()).findByCategory("fruit");
        verify(repository, org.mockito.Mockito.never()).findByCategory("FRUIT");
    }

    @Test
    void creationClearsOnlyLists() {
        warmCaches();
        var another = products.createProduct(APPLE);
        assertKeys(true, false);
        assertThat(products.getAllProducts("Fruit")).contains(another);
    }

    @Test
    void updateEvictsCardAndBothCategoriesOnlyAfterCommit() {
        warmCaches();
        products.getAllProducts("Drinks");
        String drinks = "grocery:lab3:products::category:drinks";
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            products.updateProduct(id, JUICE);
            entityManager.flush();
            assertKeys(true, true);
            assertThat(redis.hasKey(drinks)).isTrue();
        });
        assertKeys(false, false);
        assertThat(redis.hasKey(drinks)).isFalse();
        var updated = products.getProductById(id);
        assertThat(updated.price()).isEqualTo(JUICE.price());
        assertThat(products.getAllProducts("Drinks")).contains(updated);
        assertThat(products.getAllProducts("Fruit")).extracting(ProductResponse::id).doesNotContain(id);
    }

    @Test
    void rollbackKeepsOriginalJsonAndDatabasePrice() {
        warmCaches();
        String original = redis.opsForValue().get(card);
        String catalog = redis.opsForValue().get(ALL);
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            products.updateProduct(id, JUICE);
            entityManager.flush();
            assertKeys(true, true);
            tx.setRollbackOnly();
        });
        assertKeys(true, true);
        assertThat(redis.opsForValue().get(card)).isEqualTo(original);
        assertThat(redis.opsForValue().get(ALL)).isEqualTo(catalog);
        assertThat(repository.findByIdAndDeletedFalse(id).orElseThrow().getPrice()).isEqualTo(APPLE.price());
    }

    @Test
    void logicalDeletionEvictsKeysAndDoesNotCache404() throws Exception {
        warmCaches();
        products.deleteProduct(id);
        assertKeys(false, false);
        mvc.perform(get("/api/products/{id}", id)).andExpect(status().isNotFound());
        assertThat(redis.hasKey(card)).isFalse();
    }

    @Test
    void cacheAdviceRunsOutsideTransactionAdvice() {
        var advice = Arrays.stream(((Advised) products).getAdvisors())
                .map(advisor -> advisor.getAdvice().getClass().getName()).toList();
        assertThat(advice).containsSubsequence(CacheInterceptor.class.getName(), TransactionInterceptor.class.getName());
    }

    @Test
    void inventoryAndCheckoutIgnoreStaleCard(@Autowired InventoryService inventory,
                                             @Autowired CartService carts,
                                             @Autowired OrderService orders) throws Exception {
        var stale = new ProductResponse(id, "Apple", null, "Fruit", "kg", new BigDecimal("99.00"));
        redis.opsForValue().set(card, mapper.writeValueAsString(stale), java.time.Duration.ofMinutes(1));
        assertThat(products.getProductById(id)).isEqualTo(stale);
        inventory.addStock(id, new StockChangeRequest("North", BigDecimal.ONE));
        assertThat(inventory.getAvailableQuantity(id)).isEqualByComparingTo("1");
        verify(repository).existsByIdAndDeletedFalse(id);
        Long cart = carts.createCart(new CreateCartRequest(123L)).id();
        carts.addItem(cart, new AddCartItemRequest(id, BigDecimal.ONE));
        var order = orders.checkout(cart);
        assertThat(order.totalPrice()).isEqualByComparingTo(APPLE.price());
        orders.cancelOrder(order.id());
        assertThat(inventory.getAvailableQuantity(id)).isEqualByComparingTo("1");
    }

    private void warmCaches() {
        products.getProductById(id);
        products.getAllProducts(null);
        products.getAllProducts("Fruit");
        assertKeys(true, true);
    }

    private void assertKeys(boolean hasCard, boolean hasLists) {
        assertThat(redis.hasKey(card)).isEqualTo(hasCard);
        assertThat(redis.hasKey(ALL)).isEqualTo(hasLists);
        assertThat(redis.hasKey(FRUIT)).isEqualTo(hasLists);
    }
}
