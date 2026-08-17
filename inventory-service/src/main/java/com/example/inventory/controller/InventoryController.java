package com.example.inventory.controller;

import com.example.inventory.service.InventoryService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @PostMapping("/check")
    public Map<String, Object> checkInventory(@RequestBody Map<String, Object> request) {
        String productName = (String) request.get("productName");
        int quantity = (Integer) request.get("quantity");
        boolean available = inventoryService.checkAndReserve(productName, quantity);
        return Map.of(
                "productName", productName,
                "quantity", quantity,
                "available", available);
    }

    @GetMapping("/{productName}")
    public Map<String, Object> getStock(@PathVariable String productName) {
        int stock = inventoryService.getStock(productName);
        return Map.of("productName", productName, "stock", stock);
    }
}
