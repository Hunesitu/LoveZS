package com.lovezs.security;

import com.lovezs.config.AppProperties;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Bidirectional password compatibility with Django.
 *
 * <p>Existing rows in auth_user look like:
 * {@code pbkdf2_sha256$1000000$salt$base64(HMAC-SHA256-derived-key)}.
 * Spring must verify those hashes so the 5 existing users can still log in, and must
 * WRITE the same format so a rollback to Django (or Django admin) still works.
 *
 * <p>We deliberately do not use BCrypt as the default encoder: that would silently
 * break Django interoperability on rollback.
 */
public class DjangoPasswordEncoder implements PasswordEncoder {

    private static final String ALNUM =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder();
    private static final int DEFAULT_DK_BYTES = 32;

    private final int iterations;

    public DjangoPasswordEncoder(AppProperties properties) {
        this.iterations = properties.getPassword().getPbkdf2Iterations();
    }

    @Override
    public String encode(CharSequence rawPassword) {
        String salt = randomSalt(22);
        try {
            byte[] derived = pbkdf2(rawPassword.toString(), salt, iterations,
                    "PBKDF2WithHmacSHA256", DEFAULT_DK_BYTES);
            return "pbkdf2_sha256$" + iterations + "$" + salt + "$"
                    + Base64.getEncoder().encodeToString(derived);
        } catch (Exception ex) {
            throw new IllegalStateException("无法生成 Django 兼容密码哈希", ex);
        }
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null) {
            return false;
        }
        String[] parts = encodedPassword.split("\\$", -1);
        if (parts.length == 4 && ("pbkdf2_sha256".equals(parts[0]) || "pbkdf2_sha1".equals(parts[0]))) {
            try {
                String algorithm = "pbkdf2_sha256".equals(parts[0])
                        ? "PBKDF2WithHmacSHA256" : "PBKDF2WithHmacSHA1";
                int rounds = Integer.parseInt(parts[1]);
                byte[] expected = Base64.getDecoder().decode(parts[3]);
                byte[] actual = pbkdf2(rawPassword.toString(), parts[2], rounds,
                        algorithm, expected.length);
                return MessageDigest.isEqual(expected, actual);
            } catch (Exception ex) {
                return false;
            }
        }
        // Optional support for hashes written by a pure-Spring deployment.
        if (encodedPassword.startsWith("{bcrypt}")) {
            return BCRYPT.matches(rawPassword, encodedPassword.substring("{bcrypt}".length()));
        }
        // Django's bcrypt_sha256$/argon2/scrypt hashers are not used by this project.
        return false;
    }

    /** Never rewrite an already-valid Django hash. */
    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return false;
    }

    private static byte[] pbkdf2(String password, String salt, int rounds,
                                 String algorithm, int derivedBytes) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(),
                salt.getBytes(StandardCharsets.UTF_8), rounds, derivedBytes * 8);
        try {
            return SecretKeyFactory.getInstance(algorithm).generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static String randomSalt(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(ALNUM.charAt(RANDOM.nextInt(ALNUM.length())));
        }
        return sb.toString();
    }
}
