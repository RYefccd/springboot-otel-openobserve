package com.example.search.model;

import java.util.List;

public class SearchResult {

    private String city;
    private List<Hotel> hotels;
    private boolean fromCache;

    public SearchResult() {
    }

    public SearchResult(String city, List<Hotel> hotels, boolean fromCache) {
        this.city = city;
        this.hotels = hotels;
        this.fromCache = fromCache;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public List<Hotel> getHotels() {
        return hotels;
    }

    public void setHotels(List<Hotel> hotels) {
        this.hotels = hotels;
    }

    public boolean isFromCache() {
        return fromCache;
    }

    public void setFromCache(boolean fromCache) {
        this.fromCache = fromCache;
    }
}
