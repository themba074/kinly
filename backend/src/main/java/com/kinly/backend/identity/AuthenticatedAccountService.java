package com.kinly.backend.identity;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** Public application boundary for modules that require the authenticated account. */
public interface AuthenticatedAccountService {
    AuthenticatedAccount requireAccount(Jwt jwt);

    default UUID requireAccountId(Jwt jwt) {
        return requireAccount(jwt).id();
    }

    record AuthenticatedAccount(UUID id, String verifiedEmail, String displayName) {
    }
}
