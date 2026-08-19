package com.example.search.service;

import com.example.search.model.Flight;
import com.example.search.model.FlightSearchResult;
import com.example.search.model.Hotel;
import com.example.search.model.SearchResult;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.instrumentation.annotations.SpanAttribute;
import io.opentelemetry.instrumentation.annotations.WithSpan;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
public class SearchService {

    private static final Logger log = LoggerFactory.getLogger(SearchService.class);

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public SearchService(JdbcTemplate jdbc, StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @WithSpan("searchHotels")
    public SearchResult searchHotels(@SpanAttribute("search.city") String city) {
        log.info("Searching hotels in city={}", city);

        String cacheKey = "search:hotels:" + city;
        try {
            String cached = redis.opsForValue().get(cacheKey);
            if (cached != null) {
                log.info("Cache hit for key={}", cacheKey);
                Span.current().setAttribute("cache.hit", true);
                List<Hotel> hotels = objectMapper.readValue(cached, new TypeReference<List<Hotel>>() {});
                return new SearchResult(city, hotels, true);
            }
        } catch (Exception e) {
            log.warn("Failed to deserialize cache for key={}", cacheKey, e);
        }

        log.info("Cache miss for key={}", cacheKey);
        Span.current().setAttribute("cache.hit", false);

        List<Hotel> hotels = jdbc.query(
                "SELECT id, name, city, price_per_night, available_rooms, rating FROM hotels WHERE city = ?",
                (rs, rowNum) -> new Hotel(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("city"),
                        rs.getBigDecimal("price_per_night"),
                        rs.getInt("available_rooms"),
                        rs.getBigDecimal("rating")),
                city);

        try {
            String json = objectMapper.writeValueAsString(hotels);
            redis.opsForValue().set(cacheKey, json, 60, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("Failed to cache hotels for city={}", city, e);
        }

        Span.current().setAttribute("search.result.count", hotels.size());
        return new SearchResult(city, hotels, false);
    }

    @WithSpan("searchFlights")
    public FlightSearchResult searchFlights(
            @SpanAttribute("search.from") String fromCity,
            @SpanAttribute("search.to") String toCity) {
        log.info("Searching flights from={} to={}", fromCity, toCity);

        String cacheKey = "search:flights:" + fromCity + ":" + toCity;
        try {
            String cached = redis.opsForValue().get(cacheKey);
            if (cached != null) {
                log.info("Cache hit for key={}", cacheKey);
                Span.current().setAttribute("cache.hit", true);
                List<Flight> flights = objectMapper.readValue(cached, new TypeReference<List<Flight>>() {});
                return new FlightSearchResult(fromCity, toCity, flights, true);
            }
        } catch (Exception e) {
            log.warn("Failed to deserialize cache for key={}", cacheKey, e);
        }

        log.info("Cache miss for key={}", cacheKey);
        Span.current().setAttribute("cache.hit", false);

        List<Flight> flights = jdbc.query(
                "SELECT id, airline, flight_number, departure_city, arrival_city, departure_time, price, available_seats FROM flights WHERE departure_city = ? AND arrival_city = ?",
                (rs, rowNum) -> new Flight(
                        rs.getLong("id"),
                        rs.getString("airline"),
                        rs.getString("flight_number"),
                        rs.getString("departure_city"),
                        rs.getString("arrival_city"),
                        rs.getTimestamp("departure_time").toLocalDateTime(),
                        rs.getBigDecimal("price"),
                        rs.getInt("available_seats")),
                fromCity, toCity);

        try {
            String json = objectMapper.writeValueAsString(flights);
            redis.opsForValue().set(cacheKey, json, 60, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("Failed to cache flights for route={}:{}", fromCity, toCity, e);
        }

        Span.current().setAttribute("search.result.count", flights.size());
        return new FlightSearchResult(fromCity, toCity, flights, false);
    }

    @WithSpan("getHotelByName")
    public Hotel getHotelByName(@SpanAttribute("search.hotel_name") String name) {
        log.info("Getting hotel by name={}", name);
        List<Hotel> hotels = jdbc.query(
                "SELECT id, name, city, price_per_night, available_rooms, rating FROM hotels WHERE name = ?",
                (rs, rowNum) -> new Hotel(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("city"),
                        rs.getBigDecimal("price_per_night"),
                        rs.getInt("available_rooms"),
                        rs.getBigDecimal("rating")),
                name);
        return hotels.isEmpty() ? null : hotels.get(0);
    }
}
