package com.example.payment.model;

import java.math.BigDecimal;
import java.sql.Timestamp;

public class Transaction {

    private Long id;
    private String txRef;
    private String bookingRef;
    private BigDecimal amount;
    private String currency;
    private String status;
    private String paymentMethod;
    private Timestamp createdAt;
    private Timestamp paidAt;

    public Transaction() {
    }

    public Transaction(Long id, String txRef, String bookingRef, BigDecimal amount,
                       String currency, String status, String paymentMethod,
                       Timestamp createdAt, Timestamp paidAt) {
        this.id = id;
        this.txRef = txRef;
        this.bookingRef = bookingRef;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.paymentMethod = paymentMethod;
        this.createdAt = createdAt;
        this.paidAt = paidAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTxRef() {
        return txRef;
    }

    public void setTxRef(String txRef) {
        this.txRef = txRef;
    }

    public String getBookingRef() {
        return bookingRef;
    }

    public void setBookingRef(String bookingRef) {
        this.bookingRef = bookingRef;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    public Timestamp getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(Timestamp paidAt) {
        this.paidAt = paidAt;
    }
}
