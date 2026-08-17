package com.example.inventory.service;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.instrumentation.annotations.SpanAttribute;
import io.opentelemetry.instrumentation.annotations.WithSpan;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final StringRedisTemplate redis;

    public InventoryService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @WithSpan("checkAndReserveInventory")
    public boolean checkAndReserve(
            @SpanAttribute("inventory.product") String productName,
            @SpanAttribute("inventory.requested") int quantity) {

        log.info("Checking inventory for product={}, requested={}", productName, quantity);

        String key = "inventory:" + productName;
        String stockStr = redis.opsForValue().get(key);

        if (stockStr == null) {
            log.warn("No stock info found in Redis for product={}", productName);
            Span.current().setAttribute("inventory.redis.found", false);
            return false;
        }

        Span.current().setAttribute("inventory.redis.found", true);

        int currentStock = Integer.parseInt(stockStr.replace("reserved:", "0"));
        Span.current().setAttribute("inventory.current.stock", currentStock);

        boolean available = currentStock >= quantity;
        Span.current().setAttribute("inventory.sufficient", available);

        if (available) {
            int newStock = currentStock - quantity;
            redis.opsForValue().set(key, String.valueOf(newStock));
            log.info("Reserved {} units of product={}, remaining stock={}", quantity, productName, newStock);
        } else {
            log.warn("Insufficient stock for product={}, available={}, requested={}", productName, currentStock, quantity);
        }

        return available;
    }

    @WithSpan("getStock")
    public int getStock(@SpanAttribute("inventory.product") String productName) {
        log.info("Getting stock for product={}", productName);
        String key = "inventory:" + productName;
        String val = redis.opsForValue().get(key);
        if (val == null) {
            return 0;
        }
        return Integer.parseInt(val.replace("reserved:", "0"));
    }
}
