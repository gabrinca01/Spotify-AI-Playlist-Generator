package com.gabriele.spotifyai.application.port.out;

/**
 * Outbound port for encrypting and decrypting OAuth credentials at rest.
 *
 * <p>Implementation uses a symmetric key configured via environment variables.
 * Never log plain-text or encrypted token values.
 */
public interface TokenEncryptionPort {

    /**
     * Encrypts a token value for database storage.
     *
     * @param plainText the plain token
     * @return encrypted representation safe for persistence
     */
    String encrypt(String plainText);

    /**
     * Decrypts a token value loaded from the database.
     *
     * @param cipherText the encrypted token
     * @return the plain token
     */
    String decrypt(String cipherText);
}
