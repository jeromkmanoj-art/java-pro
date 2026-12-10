package com.camerarental.model;

/** A user account; passwordHash contains a derived password, never plaintext. */
public class User {
    private final int id;
    private final String fullName;
    private final String username;
    private final String passwordHash;
    private final String salt;
    private final String role;

    public User(int id, String fullName, String username, String passwordHash,
                String salt, String role) {
        this.id = id;
        this.fullName = fullName;
        this.username = username;
        this.passwordHash = passwordHash;
        this.salt = salt;
        this.role = role;
    }

    public int getId() { return id; }
    public String getFullName() { return fullName; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getSalt() { return salt; }
    public String getRole() { return role; }
}
