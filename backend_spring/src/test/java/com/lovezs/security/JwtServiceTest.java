package com.lovezs.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lovezs.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String SECRET = "the-same-jwt-secret-as-django";
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private JwtService service() {
        AppProperties properties = new AppProperties();
        properties.getJwt().setSecret(SECRET);
        properties.getJwt().setAccessTokenMinutes(60);
        properties.getJwt().setRefreshTokenMinutes(10080);
        return new JwtService(properties);
    }

    @Test
    void accessTokenHasSimpleJwtClaimsAndCanBeVerified() throws Exception {
        String token = service().createAccessToken(7);
        assertEquals(3, token.split("\\.").length);

        Map<?, ?> header = new ObjectMapper().readValue(DECODER.decode(token.split("\\.")[0]), Map.class);
        assertEquals("JWT", header.get("typ"));
        assertEquals("HS256", header.get("alg"));

        Map<?, ?> claims = new ObjectMapper().readValue(DECODER.decode(token.split("\\.")[1]), Map.class);
        assertEquals("access", claims.get("token_type"));
        assertEquals("7", claims.get("user_id"));
        assertNotNull(claims.get("exp"));
        assertNotNull(claims.get("iat"));
        assertEquals(32, String.valueOf(claims.get("jti")).length());

        JwtService.Payload payload = service().verify(token, JwtService.TYPE_ACCESS);
        assertEquals(7L, payload.userId());
    }

    @Test
    void signatureUsesRawUtf8SecretBytes() throws Exception {
        String token = service().createAccessToken(1);
        String[] parts = token.split("\\.");
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] expected = mac.doFinal((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertArrayEquals(expected, DECODER.decode(parts[2]));
    }

    @Test
    void refreshTokenCannotBeUsedAsAccessToken() {
        String refresh = service().createRefreshToken(3);
        assertThrows(JwtService.JwtException.class,
                () -> service().verify(refresh, JwtService.TYPE_ACCESS));
        assertEquals(3L, service().refreshAccessToken(refresh).isEmpty() ? -1 : 3L);
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = service().createAccessToken(1);
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThrows(JwtService.JwtException.class,
                () -> service().verify(tampered, JwtService.TYPE_ACCESS));
    }

    /** Regression for the production blocker: SimpleJWT 5.5.1 writes user_id as a string. */
    @Test
    void djangoIssuedTokenWithStringUserIdIsAccepted() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        long now = java.time.Instant.now().getEpochSecond();
        String header = encoder.encodeToString(mapper.writeValueAsBytes(
                Map.of("alg", "HS256", "typ", "JWT")));
        String payload = encoder.encodeToString(mapper.writeValueAsBytes(
                Map.of("token_type", "access", "exp", now + 3600,
                        "iat", now, "jti", "abcdef0123456789abcdef0123456789",
                        "user_id", "1")));
        String input = header + "." + payload;
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String token = input + "." + encoder.encodeToString(
                mac.doFinal(input.getBytes(StandardCharsets.US_ASCII)));

        JwtService.Payload p = service().verify(token, JwtService.TYPE_ACCESS);
        assertEquals(1L, p.userId());
        assertEquals("access", p.tokenType());
    }
}
