package com.example.booking.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "users")
public class BookingUser {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String username;
    private String name;
    private String password;
    private String role;

    protected BookingUser() {}

    public BookingUser(String username, String name, String passwordHash) {
        this.username = username;
        this.name = name;
        this.password = passwordHash;
        this.role = "USER";
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getName() { return name; }
    public String getPassword() { return password; }
    public String getRole() { return role; }
}
