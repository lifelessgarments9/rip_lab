package com.example.project;

import com.example.project.dto.request.CreateProductRequest;
import com.example.project.repository.ProductRepository;
import com.example.project.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = "grocery.cache.prefix=expiry:")
@Import(PostgresTestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ActiveProfiles("short-ttl")
class ProductCacheExpiryTest {
    @Autowired
    private ProductService products;

    @Autowired
    private StringRedisTemplate redis;

    @MockitoSpyBean
    private ProductRepository repository;

    @Test
    void expiredCardAndCatalogAreLoadedAgain() {
        var product = products.createProduct(new CreateProductRequest(
                "Pear", null, "Fruit", "kg", new BigDecimal("1.99")));
        long id = product.id();
        String card = "expiry:product::" + id;
        String list = "expiry:products::all";
        products.getProductById(id);
        products.getAllProducts(null);
        assertThat(redis.hasKey(card)).isTrue();
        assertThat(redis.hasKey(list)).isTrue();
        await().atMost(Duration.ofSeconds(8)).until(() -> !redis.hasKey(card) && !redis.hasKey(list));

        assertThat(products.getProductById(id)).isEqualTo(product);
        assertThat(products.getAllProducts(null)).contains(product);
        verify(repository, times(2)).findByIdAndDeletedFalse(id);
        verify(repository, times(2)).findByDeletedFalseOrderById();
        assertThat(redis.hasKey(card)).isTrue();
        assertThat(redis.hasKey(list)).isTrue();
    }
}
