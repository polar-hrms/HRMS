package com.polar.hrms.security.encryption;

import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmCipherTest {

    @Test
    void encryptsAndDecryptsRoundTripWithFreshIv() {
        SecretKey key = AesGcmCipher.keyFrom(AesGcmCipher.generateKey());
        byte[] plaintext = "ABCDE1234F".getBytes(StandardCharsets.UTF_8);

        byte[] first = AesGcmCipher.encrypt(key, plaintext);
        byte[] second = AesGcmCipher.encrypt(key, plaintext);

        assertThat(first).isNotEqualTo(second);
        assertThat(new String(AesGcmCipher.decrypt(key, first), StandardCharsets.UTF_8))
                .isEqualTo("ABCDE1234F");
        assertThat(new String(AesGcmCipher.decrypt(key, second), StandardCharsets.UTF_8))
                .isEqualTo("ABCDE1234F");
    }

    @Test
    void rejectsTamperedCiphertext() {
        SecretKey key = AesGcmCipher.keyFrom(AesGcmCipher.generateKey());
        byte[] payload = AesGcmCipher.encrypt(key, "123456789012".getBytes(StandardCharsets.UTF_8));
        payload[payload.length - 1] = (byte) (payload[payload.length - 1] ^ 0x01);

        assertThatThrownBy(() -> AesGcmCipher.decrypt(key, payload))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsWrongKey() {
        SecretKey first = AesGcmCipher.keyFrom(AesGcmCipher.generateKey());
        SecretKey second = AesGcmCipher.keyFrom(AesGcmCipher.generateKey());
        byte[] payload = AesGcmCipher.encrypt(first, "secret".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> AesGcmCipher.decrypt(second, payload))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void masksLongAndShortIdentifiers() {
        assertThat(EncryptionService.mask("ABCDE1234F")).isEqualTo("ABCD****234F");
        assertThat(EncryptionService.mask("1234 5678 9012")).isEqualTo("1234****9012");
        assertThat(EncryptionService.mask("A1234567")).isEqualTo("A1****67");
        assertThat(EncryptionService.mask("123")).isEqualTo("***");
        assertThat(EncryptionService.mask(null)).isNull();
    }
}
