package com.lovezs.security;

import com.lovezs.config.AppProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DjangoPasswordEncoderTest {

    /** Generated with hashlib.pbkdf2_hmac('sha256', ...) — a real Django hash. */
    private static final String DJANGO_HASH =
            "pbkdf2_sha256$1000$AbCdEfGhIjKlMnOpQrStUv$9WIJvQ3rJ6UXk3cAkPwfOpdELLPsdD5KtW+s58OyA6M=";
    private static final String PASSWORD = "lovezs-test-password";

    private DjangoPasswordEncoder encoder() {
        AppProperties properties = new AppProperties();
        properties.getPassword().setPbkdf2Iterations(1000);
        return new DjangoPasswordEncoder(properties);
    }

    @Test
    void verifiesExistingDjangoHash() {
        assertTrue(encoder().matches(PASSWORD, DJANGO_HASH));
        assertFalse(encoder().matches("wrong-password", DJANGO_HASH));
    }

    @Test
    void writesDjangoCompatibleFormat() {
        String encoded = encoder().encode(PASSWORD);
        assertTrue(encoded.startsWith("pbkdf2_sha256$1000$"));
        assertEquals(4, encoded.split("\\$", -1).length);
        assertTrue(encoder().matches(PASSWORD, encoded));
        assertFalse(encoder().upgradeEncoding(encoded));
    }
}
