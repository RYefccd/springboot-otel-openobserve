SET NAMES utf8mb4;
SET CHARACTER SET utf8mb4;

CREATE DATABASE IF NOT EXISTS search_db;
USE search_db;

CREATE TABLE IF NOT EXISTS hotels (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    city VARCHAR(100) NOT NULL,
    price_per_night DECIMAL(10,2) NOT NULL,
    available_rooms INT NOT NULL DEFAULT 0,
    rating DECIMAL(3,2) DEFAULT 0.00
);

CREATE TABLE IF NOT EXISTS flights (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    airline VARCHAR(100) NOT NULL,
    flight_number VARCHAR(20) NOT NULL,
    departure_city VARCHAR(100) NOT NULL,
    arrival_city VARCHAR(100) NOT NULL,
    departure_time DATETIME NOT NULL,
    price DECIMAL(10,2) NOT NULL,
    available_seats INT NOT NULL DEFAULT 0
);

INSERT IGNORE INTO hotels (name, city, price_per_night, available_rooms, rating)
VALUES ('北京国际酒店', 'Beijing', 599.00, 50, 4.50),
       ('上海明珠酒店', 'Shanghai', 799.00, 30, 4.70),
       ('广州白云酒店', 'Guangzhou', 499.00, 40, 4.30);

INSERT IGNORE INTO flights (airline, flight_number, departure_city, arrival_city, departure_time, price, available_seats)
VALUES ('中国国航', 'CA1234', 'Beijing', 'Shanghai', '2026-09-01 08:00:00', 1200.00, 150),
       ('东方航空', 'MU5678', 'Shanghai', 'Guangzhou', '2026-09-01 10:00:00', 900.00, 120),
       ('南方航空', 'CZ3456', 'Beijing', 'Guangzhou', '2026-09-01 14:00:00', 1500.00, 100);
