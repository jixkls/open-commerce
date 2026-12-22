package org.opencommerce.shared.crypto;

/**
 * Encrypts and decrypts secrets stored in the database (such as OAuth tokens and TOTP secrets).
 */
public interface SecretCipher {

    String encrypt(String plain);

    String decrypt(String cipherText);
}
