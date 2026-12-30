package com.example.encsearch.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

public class BirthYearHasher {

    private static final String ALGORITHM = "HmacSHA256";
    private static final int KEY_BYTES = 32;

    private final SecretKey key;

    public BirthYearHasher(String base64Key) {
        byte[] decoded = Base64.getDecoder().decode(base64Key);
        if (decoded.length != KEY_BYTES) {
            throw new IllegalArgumentException("HMAC 키는 " + KEY_BYTES + "바이트여야 합니다. 현재: " + decoded.length);
        }
        this.key = new SecretKeySpec(decoded, ALGORITHM);
    }

    public byte[] hash(int birthYear) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal(Integer.toString(birthYear).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC 계산에 실패했습니다.", e);
        }
    }
}
