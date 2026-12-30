package com.example.encsearch.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.AEADBadTagException;
import org.junit.jupiter.api.Test;

class AesCipherTest {

    private final AesCipher cipher = new AesCipher(randomKey(32));

    @Test
    void 복호화하면_원래_값이_나온다() {
        assertThat(cipher.decrypt(cipher.encrypt("1994-06-12"))).isEqualTo("1994-06-12");
        assertThat(cipher.decrypt(cipher.encrypt("가짜 회원"))).isEqualTo("가짜 회원");
    }

    @Test
    void 같은_값도_매번_다른_암호문이_된다() {
        assertThat(cipher.encrypt("1994-06-12")).isNotEqualTo(cipher.encrypt("1994-06-12"));
    }

    @Test
    void 생년월일_암호문은_38바이트다() {
        assertThat(cipher.encrypt("1994-06-12")).hasSize(38);
    }

    @Test
    void 암호문이_바뀌면_복호화에_실패한다() {
        byte[] tampered = cipher.encrypt("1994-06-12");
        tampered[tampered.length - 1] ^= 1;

        assertThatThrownBy(() -> cipher.decrypt(tampered)).hasCauseInstanceOf(AEADBadTagException.class);
    }

    @Test
    void 다른_키로는_복호화할_수_없다() {
        byte[] encrypted = cipher.encrypt("1994-06-12");
        AesCipher other = new AesCipher(randomKey(32));

        assertThatThrownBy(() -> other.decrypt(encrypted)).hasCauseInstanceOf(AEADBadTagException.class);
    }

    @Test
    void 키가_32바이트가_아니면_만들_수_없다() {
        assertThatThrownBy(() -> new AesCipher(randomKey(16))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AesCipher("")).isInstanceOf(IllegalArgumentException.class);
    }

    private static String randomKey(int size) {
        byte[] bytes = new byte[size];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
