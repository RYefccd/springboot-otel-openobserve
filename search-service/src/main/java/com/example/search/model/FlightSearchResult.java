package com.example.search.model;

import java.util.List;

public class FlightSearchResult {

    private String departureCity;
    private String arrivalCity;
    private List<Flight> flights;
    private boolean fromCache;

    public FlightSearchResult() {
    }

    public FlightSearchResult(String departureCity, String arrivalCity, List<Flight> flights, boolean fromCache) {
        this.departureCity = departureCity;
        this.arrivalCity = arrivalCity;
        this.flights = flights;
        this.fromCache = fromCache;
    }

    public String getDepartureCity() {
        return departureCity;
    }

    public void setDepartureCity(String departureCity) {
        this.departureCity = departureCity;
    }

    public String getArrivalCity() {
        return arrivalCity;
    }

    public void setArrivalCity(String arrivalCity) {
        this.arrivalCity = arrivalCity;
    }

    public List<Flight> getFlights() {
        return flights;
    }

    public void setFlights(List<Flight> flights) {
        this.flights = flights;
    }

    public boolean isFromCache() {
        return fromCache;
    }

    public void setFromCache(boolean fromCache) {
        this.fromCache = fromCache;
    }
}
