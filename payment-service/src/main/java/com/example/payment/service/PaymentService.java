package com.example.payment.service;

import com.example.payment.model.Transaction;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.instrumentation.annotations.SpanAttribute;
import io.opentelemetry.instrumentation.annotations.WithSpan;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;

    public PaymentService(JdbcTemplate jdbc, StringRedisTemplate redis) {
        this.jdbc = jdbc;
        this.redis = redis;
    }

    @WithSpan("processPayment")
    public Transaction processPayment(
            @SpanAttribute("payment.booking_ref") String bookingRef,
            @SpanAttribute("payment.amount") double amount) {

        log.info("Processing payment: bookingRef={}, amount={}", bookingRef, amount);

        String idempotentKey = "payment:idempotent:" + bookingRef;
        Boolean firstTime = redis.opsForValue().setIfAbsent(idempotentKey, "processing", 300, TimeUnit.SECONDS);

        if (Boolean.FALSE.equals(firstTime)) {
            log.info("Duplicate payment detected for bookingRef={}", bookingRef);
            Span.current().setAttribute("payment.duplicate", true);
            List<Transaction> existing = jdbc.query(
                    "SELECT id, tx_ref, booking_ref, amount, currency, status, payment_method, created_at, paid_at FROM transactions WHERE booking_ref = ?",
                    (rs, rowNum) -> new Transaction(
                            rs.getLong("id"),
                            rs.getString("tx_ref"),
                            rs.getString("booking_ref"),
                            rs.getBigDecimal("amount"),
                            rs.getString("currency"),
                            rs.getString("status"),
                            rs.getString("payment_method"),
                            rs.getTimestamp("created_at"),
                            rs.getTimestamp("paid_at")),
                    bookingRef);
            return existing.isEmpty() ? createFailedTransaction(bookingRef, amount) : existing.get(0);
        }

        Span.current().setAttribute("payment.duplicate", false);

        String txRef = "TX" + System.currentTimeMillis() + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Span.current().setAttribute("payment.tx_ref", txRef);

        jdbc.update(
                "INSERT INTO transactions (tx_ref, booking_ref, amount, currency, status, payment_method) VALUES (?, ?, ?, ?, ?, ?)",
                txRef, bookingRef, BigDecimal.valueOf(amount), "CNY", "PENDING", "card");
        Span.current().setAttribute("payment.tx.inserted", true);

        log.info("Simulating payment processing for txRef={}", txRef);
        Span.current().setAttribute("payment.processing", true);
        try {
            Thread.sleep(1500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Payment processing interrupted", e);
        }

        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update(
                "UPDATE transactions SET status = ?, paid_at = ? WHERE tx_ref = ?",
                "COMPLETED", now, txRef);
        Span.current().setAttribute("payment.status", "COMPLETED");

        redis.opsForValue().set("payment:status:" + bookingRef, "COMPLETED", 300, TimeUnit.SECONDS);
        redis.opsForValue().set(idempotentKey, "completed", 300, TimeUnit.SECONDS);

        log.info("Payment completed: bookingRef={}, txRef={}", bookingRef, txRef);

        Transaction tx = new Transaction();
        tx.setTxRef(txRef);
        tx.setBookingRef(bookingRef);
        tx.setAmount(BigDecimal.valueOf(amount));
        tx.setCurrency("CNY");
        tx.setStatus("COMPLETED");
        tx.setPaymentMethod("card");
        tx.setCreatedAt(new Timestamp(System.currentTimeMillis()));
        tx.setPaidAt(now);
        return tx;
    }

    @WithSpan("getPaymentStatus")
    public Transaction getPaymentStatus(@SpanAttribute("payment.tx_ref") String txRef) {
        log.info("Getting payment status: txRef={}", txRef);
        List<Transaction> results = jdbc.query(
                "SELECT id, tx_ref, booking_ref, amount, currency, status, payment_method, created_at, paid_at FROM transactions WHERE tx_ref = ?",
                (rs, rowNum) -> new Transaction(
                        rs.getLong("id"),
                        rs.getString("tx_ref"),
                        rs.getString("booking_ref"),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency"),
                        rs.getString("status"),
                        rs.getString("payment_method"),
                        rs.getTimestamp("created_at"),
                        rs.getTimestamp("paid_at")),
                txRef);
        if (results.isEmpty()) {
            throw new RuntimeException("Transaction not found: " + txRef);
        }
        return results.get(0);
    }

    private Transaction createFailedTransaction(String bookingRef, double amount) {
        Transaction tx = new Transaction();
        tx.setBookingRef(bookingRef);
        tx.setAmount(BigDecimal.valueOf(amount));
        tx.setCurrency("CNY");
        tx.setStatus("UNKNOWN");
        return tx;
    }
}
