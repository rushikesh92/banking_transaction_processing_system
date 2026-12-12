package com.rushikesh.banking.repository;

import com.rushikesh.banking.domain.AppUser;
import com.rushikesh.banking.domain.UserRole;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class AppUserRepository {

    private final JdbcTemplate jdbc;

    public AppUserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<AppUser> findByUsername(String username) {
        return jdbc.query("""
                        SELECT user_id, username, password_hash, role, customer_id, enabled
                          FROM app_user
                         WHERE username = ?
                        """,
                (rs, rowNum) -> new AppUser(
                        rs.getLong("user_id"),
                        rs.getString("username"),
                        rs.getString("password_hash"),
                        UserRole.valueOf(rs.getString("role")),
                        rs.getObject("customer_id", Long.class),
                        rs.getBoolean("enabled")),
                username).stream().findFirst();
    }
}
