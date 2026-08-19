package com.example.search.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "预订请求")
public class BookingRequest {

    @Schema(description = "用户ID", example = "user001")
    private String userId;

    @Schema(description = "预订类型", example = "HOTEL")
    private String itemType;

    @Schema(description = "项目名称", example = "北京国际酒店")
    private String itemName;

    @Schema(description = "数量", example = "2")
    private int quantity;

    public BookingRequest() {
    }

    public BookingRequest(String userId, String itemType, String itemName, int quantity) {
        this.userId = userId;
        this.itemType = itemType;
        this.itemName = itemName;
        this.quantity = quantity;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getItemType() {
        return itemType;
    }

    public void setItemType(String itemType) {
        this.itemType = itemType;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }
}
