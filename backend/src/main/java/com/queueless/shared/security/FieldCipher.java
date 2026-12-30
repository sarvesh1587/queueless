package com.queueless.shared.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * Encrypts single values with AES-256-GCM, for secrets the application must read back. The key is in the environment,
 * so a stolen database or backup is not enough to read them.
 *
 * <p>GCM also detects changes. The owner is part of what it authenticates, so an encrypted value copied to another
 * person's row cannot be decrypted there. The "v1" in front leaves room for a new key or algorithm.
 */
@Component
public class FieldCipher {

    private static final String VERSION = "v1.";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    public FieldCipher(SecurityProperties properties) {
        this.key = derive(properties.dataEncryptionKey());
    }

    public String encrypt(String plain, String owner) {
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        byte[] encrypted = run(Cipher.ENCRYPT_MODE, iv, plain.getBytes(StandardCharsets.UTF_8), owner);
        byte[] all = ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
        return VERSION + Base64.getEncoder().encodeToString(all);
    }

    /** Fails if the value was changed, belongs to someone else or was encrypted with another key. */
    public String decrypt(String stored, String owner) {
        if (!stored.startsWith(VERSION)) {
            throw new IllegalStateException("Unknown encryption version");
        }
        byte[] all = Base64.getDecoder().decode(stored.substring(VERSION.length()));
        byte[] plain = run(Cipher.DECRYPT_MODE, Arrays.copyOf(all, IV_BYTES),
                Arrays.copyOfRange(all, IV_BYTES, all.length), owner);
        return new String(plain, StandardCharsets.UTF_8);
    }

    private byte[] run(int mode, byte[] iv, byte[] input, String owner) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(owner.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("A stored secret cannot be read. Was DATA_ENCRYPTION_KEY changed?", ex);
        }
    }

    /** The setting is a long random text. This turns it into the 256 bits AES needs. */
    private static SecretKey derive(String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return new SecretKeySpec(mac.doFinal("queueless field encryption v1".getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Every Java runtime provides HmacSHA256", ex);
        }
    }
}
