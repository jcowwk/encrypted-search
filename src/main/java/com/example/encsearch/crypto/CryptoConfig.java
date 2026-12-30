package com.example.encsearch.crypto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CryptoConfig {

    @Bean
    AesCipher aesCipher(@Value("${app.crypto.key}") String key) {
        return new AesCipher(key);
    }

    @Bean
    BirthYearHasher birthYearHasher(@Value("${app.crypto.hmac-key}") String key) {
        return new BirthYearHasher(key);
    }
}
