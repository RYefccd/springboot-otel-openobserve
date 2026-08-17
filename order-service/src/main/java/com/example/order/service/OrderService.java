package com.example.order.service;

import com.example.order.model.Order;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.instrumentation.annotations.SpanAttribute;
import io.opentelemetry.instrumentation.annotations.WithSpan;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final RestTemplate restTemplate;

    public OrderService(JdbcTemplate jdbc, StringRedisTemplate redis, RestTemplate restTemplate) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.restTemplate = restTemplate;
    }

    @WithSpan("createOrder")
    public Order createOrder(
            @SpanAttribute("order.product") String productName,
            @SpanAttribute("order.quantity") int quantity) {

        log.info("Creating order for product={}, quantity={}", productName, quantity);

        Span.current().setAttribute("order.idempotency.key", "order-" + System.nanoTime());

        String cacheKey = "inventory:" + productName;
        String cached = redis.opsForValue().get(cacheKey);
        if (cached != null) {
            log.info("Cache hit for key={}", cacheKey);
            Span.current().setAttribute("cache.hit", true);
        } else {
            log.info("Cache miss for key={}", cacheKey);
            Span.current().setAttribute("cache.hit", false);
        }

        String inventoryUrl = "http://inventory-service:8082/api/inventory/check";
        Map<String, Object> checkRequest = Map.of("productName", productName, "quantity", quantity);
        Map<String, Object> inventoryResult = restTemplate.postForObject(inventoryUrl, checkRequest, Map.class);

        boolean available = inventoryResult != null && Boolean.TRUE.equals(inventoryResult.get("available"));
        Span.current().setAttribute("inventory.available", available);

        if (!available) {
            throw new RuntimeException("Inventory not available for product: " + productName);
        }

        redis.opsForValue().set(cacheKey, "reserved:" + quantity);

        String status = "CONFIRMED";
        jdbc.update(
                "INSERT INTO orders (product_name, quantity, status) VALUES (?, ?, ?)",
                productName, quantity, status);

        Long orderId = jdbc.queryForObject(
                "SELECT LAST_INSERT_ID()", Long.class);
        Span.current().setAttribute("order.id", orderId != null ? orderId : 0L);

        Order order = new Order(orderId, productName, quantity, status);
        log.info("Order created successfully: id={}", orderId);
        return order;
    }

    @WithSpan("getOrder")
    public Order getOrder(@SpanAttribute("order.id") Long id) {
        log.info("Fetching order id={}", id);
        return jdbc.queryForObject(
                "SELECT id, product_name, quantity, status FROM orders WHERE id = ?",
                (rs, rowNum) -> new Order(
                        rs.getLong("id"),
                        rs.getString("product_name"),
                        rs.getInt("quantity"),
                        rs.getString("status")),
                id);
    }

    @WithSpan("listOrders")
    public List<Order> listOrders() {
        log.info("Listing all orders");
        return jdbc.query(
                "SELECT id, product_name, quantity, status FROM orders",
                (rs, rowNum) -> new Order(
                        rs.getLong("id"),
                        rs.getString("product_name"),
                        rs.getInt("quantity"),
                        rs.getString("status")));
    }
}
