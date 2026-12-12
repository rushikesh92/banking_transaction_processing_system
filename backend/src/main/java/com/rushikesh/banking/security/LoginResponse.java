package com.rushikesh.banking.security;

public record LoginResponse(String accessToken, String tokenType, long expiresInSeconds) {
}
