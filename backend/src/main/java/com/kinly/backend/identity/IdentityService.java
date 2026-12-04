package com.kinly.backend.identity;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IdentityService {
    private final IdentityProvider provider;
    private final IdentityAccountRepository accounts;
    private final DeviceRepository devices;

    IdentityService(IdentityProvider provider, IdentityAccountRepository accounts,
            DeviceRepository devices) {
        this.provider = provider;
        this.accounts = accounts;
        this.devices = devices;
    }

    @Transactional
    public Profile me(Jwt jwt) {
        AuthenticatedAccount account = authenticate(jwt);
        return new Profile(account.id().toString(), account.email(), account.displayName());
    }

    @Transactional
    AuthenticatedAccount authenticate(Jwt jwt) {
        AuthenticatedAccount account = account(jwt);
        if (devices.isSessionRevoked(SessionKey.from(jwt))) {
            throw new IdentityFailure("SESSION_REVOKED");
        }
        return account;
    }

    @Transactional
    AuthenticatedAccount authenticateForRevocation(Jwt jwt) {
        return account(jwt);
    }

    private AuthenticatedAccount account(Jwt jwt) {
        VerifiedIdentity identity = provider.verify(jwt);
        IdentityAccountRepository.Account account = accounts.upsert(identity);
        if (!"ACTIVE".equals(account.state())) {
            throw new IdentityFailure("ACCOUNT_DISABLED");
        }
        return new AuthenticatedAccount(account.id(), account.email(), account.displayName());
    }

    record AuthenticatedAccount(UUID id, String email, String displayName) {
    }

    record Profile(String id, String verifiedEmail, String displayName) {
    }
}
