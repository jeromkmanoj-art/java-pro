package com.camerarental.service;

import com.camerarental.exception.InvalidUserInputException;
import com.camerarental.model.User;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.*;
import java.util.Base64;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** MySQL-backed implementation of account registration and authentication. */
public class JdbcUserOperations implements UserOperations {
    private String dbUrl() {
        return "jdbc:mysql://localhost:3306/camera_rental?serverTimezone=UTC&allowPublicKeyRetrieval=true";
    }

    private Connection connect() throws SQLException {
        String user = System.getenv().getOrDefault("CAM_DB_USER", "kjit123");
        String password = System.getenv().getOrDefault("CAM_DB_PASSWORD", "kjit123");
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new SQLException("MySQL JDBC driver is not available", e);
        }
        return DriverManager.getConnection(dbUrl(), user, password);
    }

    private String hash(String password, String salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), Base64.getDecoder().decode(salt), 120000, 256);
        try {
            return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());
        } finally { spec.clearPassword(); }
    }

    @Override
    public void register(String fullName, String username, String password)
            throws InvalidUserInputException, SQLException, GeneralSecurityException {
        if (fullName == null || username == null || password == null
                || fullName.trim().length() < 2
                || !username.trim().matches("[a-zA-Z0-9_]{3,50}")
                || password.length() < 6) {
            throw new InvalidUserInputException("Check your name, username and password.");
        }
        fullName = fullName.trim();
        username = username.trim().toLowerCase(Locale.ROOT);
        try (Connection c = connect()) {
            try (PreparedStatement q = c.prepareStatement("SELECT id FROM users WHERE username = ?")) {
                q.setString(1, username);
                try (ResultSet rs = q.executeQuery()) {
                    if (rs.next()) throw new InvalidUserInputException("Username already exists.");
                }
            }
            byte[] saltBytes = new byte[16];
            new SecureRandom().nextBytes(saltBytes);
            String salt = Base64.getEncoder().encodeToString(saltBytes);
            try (PreparedStatement q = c.prepareStatement("INSERT INTO users (full_name, username, password_hash, salt, role) VALUES (?, ?, ?, ?, 'USER')")) {
                q.setString(1, fullName);
                q.setString(2, username);
                q.setString(3, hash(password, salt));
                q.setString(4, salt);
                q.executeUpdate();
            }
        }
    }

    @Override
    public User authenticate(String username, String password, String requestedRole)
            throws InvalidUserInputException, SQLException, GeneralSecurityException {
        if (username == null || password == null || requestedRole == null
                || username.trim().isEmpty() || password.isEmpty()
                || !(requestedRole.equalsIgnoreCase("USER") || requestedRole.equalsIgnoreCase("ADMIN"))) {
            throw new InvalidUserInputException("Username, password and a valid role are required.");
        }
        String sql = "SELECT id, full_name, username, password_hash, salt, role FROM users WHERE username = ?";
        try (Connection c = connect(); PreparedStatement q = c.prepareStatement(sql)) {
            q.setString(1, username.trim().toLowerCase(Locale.ROOT));
            try (ResultSet rs = q.executeQuery()) {
                if (!rs.next()) throw new InvalidUserInputException("Invalid username, password or role.");
                String stored = rs.getString("password_hash"), salt = rs.getString("salt"), role = rs.getString("role");
                boolean valid;
                try {
                    valid = MessageDigest.isEqual(Base64.getDecoder().decode(stored), Base64.getDecoder().decode(hash(password, salt)));
                } catch (IllegalArgumentException e) { valid = false; }
                if (!valid || !role.equalsIgnoreCase(requestedRole)) throw new InvalidUserInputException("Invalid username, password or role.");
                return new User(rs.getInt("id"), rs.getString("full_name"), rs.getString("username"), stored, salt, role);
            }
        }
    }
}
