package com.example.booking_service.idempotency;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
public class RequestHashCalculator {

    private static final String HASH_ALGORITHM = "SHA-256";
    private static final String DELIMITER = "\n";

    public String calculate(String httpMethod, String requestPath, byte[] body) {
        MessageDigest digest = createDigest();
        digest.update(httpMethod.getBytes(StandardCharsets.UTF_8));
        digest.update(DELIMITER.getBytes(StandardCharsets.UTF_8));
        digest.update(requestPath.getBytes(StandardCharsets.UTF_8));
        digest.update(DELIMITER.getBytes(StandardCharsets.UTF_8));
        digest.update(body);
        return HexFormat.of().formatHex(digest.digest());
    }

    private MessageDigest createDigest() {
        try {
            return MessageDigest.getInstance(HASH_ALGORITHM);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Missing required digest algorithm: " + HASH_ALGORITHM, exception);
        }
    }
}
