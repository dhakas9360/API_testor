package com.pulsewatch.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class SecretCipherTest {

    private final SecretCipher cipher = new SecretCipher(key(1));

    @Test
    void decryptsWhatItEncrypted() {
        String encrypted = cipher.encrypt("Bearer abc");

        assertThat(encrypted).doesNotContain("abc").isNotEqualTo(cipher.encrypt("Bearer abc"));
        assertThat(cipher.decrypt(encrypted)).isEqualTo("Bearer abc");
    }

    @Test
    void rejectsAnotherKeyAndDamagedText() {
        String encrypted = cipher.encrypt("Bearer abc");

        assertThatThrownBy(() -> new SecretCipher(key(2)).decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cipher.decrypt("c2hvcnQ=")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesABadKey() {
        assertThatThrownBy(() -> new SecretCipher("too-short")).isInstanceOf(IllegalStateException.class);
        assertThat(new SecretCipher("").hasKey()).isFalse();
    }

    private static String key(int fill) {
        byte[] bytes = new byte[32];
        Arrays.fill(bytes, (byte) fill);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
