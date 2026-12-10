-- ============================================================
-- CAMERA RENTAL SYSTEM - DATABASE SETUP SCRIPT FOR MYSQL WORKBENCH
-- Run this entire script in MySQL Workbench (Click the Lightning Bolt ⚡ icon)
-- ============================================================

-- 1. Create Database
CREATE DATABASE IF NOT EXISTS camera_rental
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE camera_rental;

-- 2. Create Users Table
CREATE TABLE IF NOT EXISTS users (
    id INT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    username VARCHAR(50) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    salt VARCHAR(255) NOT NULL,
    role ENUM('USER', 'ADMIN') NOT NULL DEFAULT 'USER',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- 3. Create Cameras Table
CREATE TABLE IF NOT EXISTS cameras (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    category VARCHAR(50) NOT NULL,
    price DECIMAL(10, 2) NOT NULL,
    image_url VARCHAR(500) DEFAULT NULL,
    is_rented BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- 4. Create Rentals Table
CREATE TABLE IF NOT EXISTS rentals (
    id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    camera_id INT NOT NULL,
    rented_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    returned_at TIMESTAMP NULL DEFAULT NULL,
    CONSTRAINT fk_rental_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_rental_camera FOREIGN KEY (camera_id) REFERENCES cameras(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 5. Create Bookings Table (Customer checkout with Phone & Email)
CREATE TABLE IF NOT EXISTS bookings (
    id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NULL,
    customer_name VARCHAR(100) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    email VARCHAR(100) NOT NULL,
    rental_days INT NOT NULL DEFAULT 1,
    total_amount DECIMAL(10, 2) NOT NULL,
    status ENUM('CONFIRMED', 'COLLECTED', 'RETURNED', 'CANCELLED') NOT NULL DEFAULT 'CONFIRMED',
    notes VARCHAR(500) DEFAULT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- 6. Create Booking Items Table
CREATE TABLE IF NOT EXISTS booking_items (
    id INT AUTO_INCREMENT PRIMARY KEY,
    booking_id INT NOT NULL,
    camera_id INT NOT NULL,
    daily_price DECIMAL(10, 2) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_bi_booking FOREIGN KEY (booking_id) REFERENCES bookings(id) ON DELETE CASCADE,
    CONSTRAINT fk_bi_camera FOREIGN KEY (camera_id) REFERENCES cameras(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 7. Insert Sample Equipment (Only if cameras table is empty)
INSERT INTO cameras (name, category, price, image_url, is_rented)
SELECT * FROM (
    SELECT 'Sony Alpha A7 IV Mirrorless' AS name, 'Cameras' AS category, 45.00 AS price, 'https://images.unsplash.com/photo-1516035069371-29a1b244cc32?auto=format&fit=crop&w=800&q=80' AS image_url, FALSE AS is_rented UNION ALL
    SELECT 'Canon EOS R5 Full-Frame', 'Cameras', 65.00, 'https://images.unsplash.com/photo-1502920917128-1aa500764cbd?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'Blackmagic Pocket Cinema 6K Pro', 'Cameras', 55.00, 'https://images.unsplash.com/photo-1526170375885-4d8ecf77b99f?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'Sony FE 24-70mm f/2.8 GM II Lens', 'Lenses', 30.00, 'https://images.unsplash.com/photo-1617005082133-548c4dd27f35?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'Canon RF 70-200mm f/2.8 L IS USM', 'Lenses', 35.00, 'https://images.unsplash.com/photo-1584365685547-9a5fb6f3a70c?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'Aputure LS 300x Bi-Color LED Light', 'Lighting', 25.00, 'https://images.unsplash.com/photo-1527011046414-4781f1f94f8c?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'Godox SL-60W Video Light Kit', 'Lighting', 18.00, 'https://images.unsplash.com/photo-1508700115892-45ecd05ae2ad?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'Manfrotto 504X Fluid Video Head & Tripod', 'Tripods', 20.00, 'https://images.unsplash.com/photo-1533158307587-828f0a76ef96?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'DJI RS 3 Pro 3-Axis Gimbal Stabilizer', 'Tripods', 38.00, 'https://images.unsplash.com/photo-1581591524425-c7e0978865fc?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'Rode Wireless PRO Dual Microphone Kit', 'Audio', 22.00, 'https://images.unsplash.com/photo-1590602847861-f357a9332bbc?auto=format&fit=crop&w=800&q=80', FALSE UNION ALL
    SELECT 'Sennheiser MKH 416 Shotgun Microphone', 'Audio', 28.00, 'https://images.unsplash.com/photo-1520523839898-50712825e617?auto=format&fit=crop&w=800&q=80', FALSE
) AS sample_data
WHERE NOT EXISTS (SELECT 1 FROM cameras LIMIT 1);

-- 6. Setup / ensure user privileges
-- Creates 'kjit123'@'localhost' so backend can connect using either root or kjit123
CREATE USER IF NOT EXISTS 'kjit123'@'localhost' IDENTIFIED BY 'kjit123';
GRANT ALL PRIVILEGES ON camera_rental.* TO 'kjit123'@'localhost';
GRANT ALL PRIVILEGES ON camera_rental.* TO 'root'@'localhost';
FLUSH PRIVILEGES;

-- Verification Queries
SELECT 'Database setup completed successfully!' AS status;
SELECT table_name, table_rows FROM information_schema.tables WHERE table_schema = 'camera_rental';
