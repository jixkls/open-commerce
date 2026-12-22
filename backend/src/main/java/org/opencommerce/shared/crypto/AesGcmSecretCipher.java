package org.opencommerce.shared.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class AesGcmSecretCipher implements SecretCipher {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom;

    @Autowired
    public AesGcmSecretCipher(EncryptionProperties properties) {
        this(decodeKey(properties.encryptionKey()));
    }

    public AesGcmSecretCipher(byte[] rawKey) {
        if (rawKey == null || rawKey.length != KEY_BYTES) {
            throw new IllegalArgumentException("Encryption key must decode to exactly 32 bytes (AES-256).");
        }
        this.secretKey = new SecretKeySpec(Arrays.copyOf(rawKey, rawKey.length), "AES");
        this.secureRandom = new SecureRandom();
    }

    @Override
    public String encrypt(String plain) {
        Objects.requireNonNull(plain, "Plaintext must not be null");
        try {
            byte[] iv = new byte[IV_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));

            byte[] output = new byte[IV_BYTES + encrypted.length];
            System.arraycopy(iv, 0, output, 0, IV_BYTES);
            System.arraycopy(encrypted, 0, output, IV_BYTES, encrypted.length);
            return Base64.getEncoder().encodeToString(output);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to encrypt secret value", ex);
        }
    }

    @Override
    public String decrypt(String cipherText) {
        Objects.requireNonNull(cipherText, "Ciphertext must not be null");
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(cipherText);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Ciphertext is not valid Base64", ex);
        }

        if (decoded.length <= IV_BYTES + (TAG_BITS / Byte.SIZE)) {
            throw new IllegalArgumentException("Ciphertext payload is too short");
        }

        try {
            byte[] iv = Arrays.copyOfRange(decoded, 0, IV_BYTES);
            byte[] encrypted = Arrays.copyOfRange(decoded, IV_BYTES, decoded.length);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to decrypt secret value", ex);
        }
    }

    private static byte[] decodeKey(String base64Key) {
        try {
            return Base64.getDecoder().decode(base64Key);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("opencommerce.security.encryption-key must be valid Base64", ex);
        }
    }
}
