package com.example.project.config;

import com.example.project.dto.response.ProductResponse;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.time.Duration;
import java.util.List;

@Configuration
// Кэш оборачивает транзакционный аспект: попадание не открывает транзакцию JPA.
@EnableCaching(order = Ordered.LOWEST_PRECEDENCE - 1)
public class CacheConfig {

    @Bean
    RedisCacheManager cacheManager(RedisConnectionFactory connection, ObjectMapper mapper,
                                   @Value("${grocery.cache.prefix}") String prefix,
                                   @Value("${grocery.cache.product-ttl}") Duration productTtl,
                                   @Value("${grocery.cache.products-ttl}") Duration productsTtl) {
        var types = mapper.getTypeFactory();
        var card = types.constructType(ProductResponse.class);
        var catalog = types.constructCollectionType(List.class, ProductResponse.class);
        var writer = RedisCacheWriter.nonLockingRedisCacheWriter(connection, BatchStrategies.scan(100));
        return RedisCacheManager.builder(writer)
                .withCacheConfiguration("product", jsonCache(mapper, card, prefix, productTtl))
                .withCacheConfiguration("products", jsonCache(mapper, catalog, prefix, productsTtl))
                .disableCreateOnMissingCache()
                .transactionAware()
                .build();
    }

    private RedisCacheConfiguration jsonCache(ObjectMapper mapper, JavaType type, String prefix, Duration ttl) {
        var serializer = new Jackson2JsonRedisSerializer<>(mapper, type);
        return RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith(prefix)
                .entryTtl(ttl)
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(serializer));
    }
}
