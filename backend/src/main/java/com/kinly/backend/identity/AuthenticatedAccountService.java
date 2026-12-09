package com.kinly.backend.identity;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** Public application boundary for modules that require the authenticated account. */
public interface AuthenticatedAccountService {
    UUID requireAccountId(Jwt jwt);
}
