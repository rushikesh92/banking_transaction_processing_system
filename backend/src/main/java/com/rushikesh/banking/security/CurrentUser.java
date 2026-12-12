package com.rushikesh.banking.security;

import com.rushikesh.banking.domain.UserRole;
import org.springframework.security.oauth2.jwt.Jwt;

public record CurrentUser(long userId, String username, UserRole role, Long customerId) {

    public static CurrentUser from(Jwt jwt) {
        Number userId = jwt.getClaim(JwtService.CLAIM_USER_ID);
        Number customerId = jwt.getClaim(JwtService.CLAIM_CUSTOMER_ID);
        return new CurrentUser(
                userId.longValue(),
                jwt.getSubject(),
                UserRole.valueOf(jwt.getClaimAsString(JwtService.CLAIM_ROLE)),
                customerId == null ? null : customerId.longValue());
    }
}
