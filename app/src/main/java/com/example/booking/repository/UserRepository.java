package com.example.booking.repository;

import com.example.booking.domain.BookingUser;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface UserRepository extends JpaRepository<BookingUser, Long> {
    Optional<BookingUser> findByUsername(String username);
}
