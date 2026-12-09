package com.kinly.backend.identity;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
final class IdentityAuthenticatedAccountService implements AuthenticatedAccountService {
    private final IdentityService identity;

    IdentityAuthenticatedAccountService(IdentityService identity) {
        this.identity = identity;
    }

    @Override
    public AuthenticatedAccount requireAccount(Jwt jwt) {
        IdentityService.AuthenticatedAccount account = identity.authenticate(jwt);
        return new AuthenticatedAccount(account.id(), account.email(), account.displayName());
    }
}
