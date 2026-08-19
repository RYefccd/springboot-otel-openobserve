package com.example.payment.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "支付请求")
public class PaymentRequest {

    @Schema(description = "预订参考号", example = "BK17871030222183E4DFC")
    private String bookingRef;

    @Schema(description = "支付金额", example = "1198.0")
    private double amount;

    public PaymentRequest() {
    }

    public PaymentRequest(String bookingRef, double amount) {
        this.bookingRef = bookingRef;
        this.amount = amount;
    }

    public String getBookingRef() {
        return bookingRef;
    }

    public void setBookingRef(String bookingRef) {
        this.bookingRef = bookingRef;
    }

    public double getAmount() {
        return amount;
    }

    public void setAmount(double amount) {
        this.amount = amount;
    }
}
