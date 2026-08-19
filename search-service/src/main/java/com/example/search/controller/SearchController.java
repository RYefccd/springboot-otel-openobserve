package com.example.search.controller;

import com.example.search.model.BookingRequest;
import com.example.search.model.FlightSearchResult;
import com.example.search.model.Hotel;
import com.example.search.model.SearchResult;
import com.example.search.service.SearchService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.instrumentation.annotations.WithSpan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/api/search")
@Tag(name = "搜索服务", description = "酒店和航班搜索接口")
public class SearchController {

    private static final Logger log = LoggerFactory.getLogger(SearchController.class);

    private final SearchService searchService;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;

    public SearchController(SearchService searchService, ObjectMapper objectMapper) {
        this.searchService = searchService;
        this.objectMapper = objectMapper;
        this.restTemplate = new RestTemplate();
    }

    @Operation(summary = "搜索酒店", description = "根据城市搜索可用酒店，支持Redis缓存")
    @GetMapping("/hotels")
    public SearchResult searchHotels(@Parameter(description = "城市名称", schema = @Schema(defaultValue = "Beijing")) @RequestParam String city) {
        return searchService.searchHotels(city);
    }

    @Operation(summary = "搜索航班", description = "根据出发城市和到达城市搜索航班")
    @GetMapping("/flights")
    public FlightSearchResult searchFlights(@Parameter(description = "出发城市", schema = @Schema(defaultValue = "Beijing")) @RequestParam String from, 
                                           @Parameter(description = "到达城市", schema = @Schema(defaultValue = "Shanghai")) @RequestParam String to) {
        return searchService.searchFlights(from, to);
    }

    @Operation(summary = "预订酒店", description = "创建酒店预订，触发完整支付流程")
    @SuppressWarnings("unchecked")
    @PostMapping("/book")
    @WithSpan("searchAndBook")
    public Map<String, Object> bookItem(@RequestBody BookingRequest request) {
        log.info("Book item: userId={}, type={}, name={}, quantity={}",
                request.getUserId(), request.getItemType(), request.getItemName(), request.getQuantity());

        Span.current().setAttribute("booking.user_id", request.getUserId());
        Span.current().setAttribute("booking.item_type", request.getItemType());
        Span.current().setAttribute("booking.item_name", request.getItemName());
        Span.current().setAttribute("booking.quantity", request.getQuantity());

        BigDecimal unitPrice = resolveUnitPrice(request.getItemType(), request.getItemName());
        if (unitPrice == null) {
            throw new RuntimeException("Item not found: " + request.getItemName());
        }

        Span.current().setAttribute("booking.unit_price", unitPrice.doubleValue());

        try {
            Map<String, Object> bookingPayload = Map.of(
                    "userId", request.getUserId(),
                    "itemType", request.getItemType(),
                    "itemName", request.getItemName(),
                    "quantity", request.getQuantity(),
                    "unitPrice", unitPrice.doubleValue());

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Connection", "close");
            headers.remove("Upgrade");

            HttpEntity<String> entity = new HttpEntity<>(objectMapper.writeValueAsString(bookingPayload), headers);

            ResponseEntity<Map> response = restTemplate.exchange(
                    "http://booking-service:8082/api/bookings",
                    HttpMethod.POST,
                    entity,
                    Map.class);

            if (response.getStatusCode() != HttpStatus.OK || response.getBody() == null) {
                throw new RuntimeException("Booking service returned status: " + response.getStatusCode());
            }

            Map<String, Object> bookingResult = response.getBody();

            Span.current().setAttribute("booking.ref", String.valueOf(bookingResult.get("bookingRef")));
            Span.current().setAttribute("booking.status", String.valueOf(bookingResult.get("status")));

            log.info("Booking completed: ref={}, status={}", bookingResult.get("bookingRef"), bookingResult.get("status"));
            return bookingResult;

        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to call booking service", e);
        }
    }

    private BigDecimal resolveUnitPrice(String itemType, String itemName) {
        if ("HOTEL".equalsIgnoreCase(itemType)) {
            Hotel hotel = searchService.getHotelByName(itemName);
            return hotel != null ? hotel.getPricePerNight() : null;
        }
        return null;
    }
}
