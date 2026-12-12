package com.rushikesh.banking.domain;

public record AppUser(
        long userId,
        String username,
        String passwordHash,
        UserRole role,
        Long customerId,
        boolean enabled) {
}
