package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.application.port.out.TokenEncryptionPort;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Test profile token encryption — identity passthrough for unit/integration tests without secrets.
 */
@Profile("test")
@Primary
@Component
public class TestTokenEncryptionService implements TokenEncryptionPort {

    @Override
    public String encrypt(String plainText) {
        return plainText;
    }

    @Override
    public String decrypt(String cipherText) {
        return cipherText;
    }
}
