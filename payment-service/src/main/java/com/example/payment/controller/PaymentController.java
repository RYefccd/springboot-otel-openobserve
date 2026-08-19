package com.example.payment.controller;

import com.example.payment.model.PaymentRequest;
import com.example.payment.model.Transaction;
import com.example.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/payments")
@Tag(name = "支付服务", description = "支付处理接口")
public class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Operation(summary = "处理支付", description = "处理预订支付，包含幂等性检查和1.5秒模拟支付处理")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "支付处理成功",
            content = @io.swagger.v3.oas.annotations.media.Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = PaymentRequest.class),
                    examples = @io.swagger.v3.oas.annotations.media.ExampleObject(
                            name = "成功示例",
                            value = "{\"txRef\":\"TX123\",\"bookingRef\":\"BK123\",\"amount\":1198.0,\"currency\":\"CNY\",\"status\":\"COMPLETED\",\"paymentMethod\":\"card\"}")))
    @PostMapping
    public Map<String, Object> processPayment(@RequestBody PaymentRequest request) {
        String bookingRef = request.getBookingRef();
        double amount = request.getAmount();

        log.info("Payment request: bookingRef={}, amount={}", bookingRef, amount);

        Transaction tx = paymentService.processPayment(bookingRef, amount);

        return Map.of(
                "txRef", tx.getTxRef() != null ? tx.getTxRef() : "",
                "bookingRef", tx.getBookingRef() != null ? tx.getBookingRef() : "",
                "amount", tx.getAmount() != null ? tx.getAmount().doubleValue() : 0.0,
                "currency", tx.getCurrency() != null ? tx.getCurrency() : "CNY",
                "status", tx.getStatus() != null ? tx.getStatus() : "UNKNOWN",
                "paymentMethod", tx.getPaymentMethod() != null ? tx.getPaymentMethod() : "card");
    }

    @Operation(summary = "查询支付状态", description = "根据交易参考号查询支付状态")
    @GetMapping("/{txRef}")
    public Map<String, Object> getPayment(@Parameter(description = "交易参考号", schema = @Schema(defaultValue = "TX1787103022")) @PathVariable String txRef) {
        Transaction tx = paymentService.getPaymentStatus(txRef);
        return Map.of(
                "txRef", tx.getTxRef(),
                "bookingRef", tx.getBookingRef(),
                "amount", tx.getAmount().doubleValue(),
                "currency", tx.getCurrency(),
                "status", tx.getStatus(),
                "paymentMethod", tx.getPaymentMethod());
    }
}
