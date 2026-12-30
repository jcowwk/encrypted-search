package com.example.encsearch.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class BirthYearHasherTest {

    private final BirthYearHasher hasher = new BirthYearHasher(randomKey(32));

    @Test
    void 같은_연도는_항상_같은_지문이_된다() {
        assertThat(hasher.hash(1984)).hasSize(32).isEqualTo(hasher.hash(1984));
    }

    @Test
    void 연도가_다르면_지문도_다르다() {
        assertThat(hasher.hash(1984)).isNotEqualTo(hasher.hash(1985));
    }

    @Test
    void 키가_다르면_같은_연도도_지문이_다르다() {
        assertThat(hasher.hash(1984)).isNotEqualTo(new BirthYearHasher(randomKey(32)).hash(1984));
    }

    @Test
    void 키가_32바이트가_아니면_만들_수_없다() {
        assertThatThrownBy(() -> new BirthYearHasher(randomKey(16))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BirthYearHasher("")).isInstanceOf(IllegalArgumentException.class);
    }

    private static String randomKey(int size) {
        byte[] bytes = new byte[size];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
