package com.lovezs.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lovezs.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Byte-level compatible with djangorestframework-simplejwt.
 *
 * <p>simplejwt signs with HMAC-SHA256 over the raw UTF-8 bytes of SIGNING_KEY and emits:
 * <pre>
 * header : {"typ":"JWT","alg":"HS256"}
 * payload: {"token_type":"access","exp":...,"iat":...,"jti":"<uuid4 hex>","user_id":1}
 * </pre>
 *
 * <p>We hand-roll the codec instead of using jjwt on purpose: jjwt enforces a
 * 256-bit minimum HMAC key, while simplejwt happily signs with whatever string is in
 * JWT_SECRET_KEY. Using jjwt would reject the production secret if it is short.
 */
@Service
@RequiredArgsConstructor
public class JwtService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private final AppProperties properties;
    private final ObjectMapper mapper = new ObjectMapper();
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    public record Payload(long userId, String tokenType, long exp, long iat, String jti) {
    }

    public String createAccessToken(long userId) {
        return create(userId, TYPE_ACCESS, properties.getJwt().getAccessTokenMinutes());
    }

    public String createRefreshToken(long userId) {
        return create(userId, TYPE_REFRESH, properties.getJwt().getRefreshTokenMinutes());
    }

    /** Used by the {refresh} login fallback in the Vue client. */
    public String refreshAccessToken(String refreshToken) {
        Payload payload = verify(refreshToken, TYPE_REFRESH);
        return createAccessToken(payload.userId());
    }

    public Payload verify(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            throw new JwtException("缺少令牌");
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new JwtException("令牌格式错误");
        }
        try {
            Map<?, ?> header = mapper.readValue(B64D.decode(parts[0]), Map.class);
            if (!"HS256".equals(String.valueOf(header.get("alg")))) {
                throw new JwtException("不支持的签名算法");
            }
            byte[] expectedSig = hmac(parts[0] + "." + parts[1]);
            byte[] actualSig = B64D.decode(parts[2]);
            if (!MessageDigest.isEqual(expectedSig, actualSig)) {
                throw new JwtException("令牌签名无效");
            }

            Map<?, ?> claims = mapper.readValue(B64D.decode(parts[1]), Map.class);
            long exp = ((Number) claims.get("exp")).longValue();
            if (exp <= Instant.now().getEpochSecond()) {
                throw new JwtException("令牌已过期");
            }
            String type = String.valueOf(claims.get("token_type"));
            if (expectedType != null && !expectedType.equals(type)) {
                throw new JwtException("令牌类型不匹配");
            }
            // Production observation (SimpleJWT 5.5.1): user_id is serialised as a
            // STRING ("1") even though auth_user.id is an integer column. Accept
            // both shapes, otherwise every Django-issued token would be rejected
            // after the cutover and all logged-in users would be signed out.
            Object userId = claims.get("user_id");
            long uid;
            if (userId instanceof Number n) {
                uid = n.longValue();
            } else if (userId instanceof String s && !s.isBlank()) {
                try {
                    uid = Long.parseLong(s.trim());
                } catch (NumberFormatException ex) {
                    throw new JwtException("令牌 user_id 无效");
                }
            } else {
                throw new JwtException("令牌缺少 user_id");
            }
            long iat = claims.get("iat") instanceof Number n ? n.longValue() : 0L;
            Object jtiClaim = claims.get("jti");
            return new Payload(uid, type, exp, iat,
                    jtiClaim == null ? "" : String.valueOf(jtiClaim));
        } catch (JwtException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new JwtException("令牌解析失败");
        }
    }

    private String create(long userId, String type, long minutes) {
        try {
            long now = Instant.now().getEpochSecond();
            Map<String, Object> header = new LinkedHashMap<>();
            header.put("typ", "JWT");
            header.put("alg", "HS256");

            Map<String, Object> claims = new LinkedHashMap<>();
            claims.put("token_type", type);
            claims.put("exp", now + minutes * 60L);
            claims.put("iat", now);
            claims.put("jti", UUID.randomUUID().toString().replace("-", ""));
            // SimpleJWT writes this claim as a string; match it so a rollback to
            // Django keeps accepting tokens issued while Spring was live.
            claims.put("user_id", String.valueOf(userId));

            String head = B64.encodeToString(mapper.writeValueAsBytes(header));
            String body = B64.encodeToString(mapper.writeValueAsBytes(claims));
            String signingInput = head + "." + body;
            return signingInput + "." + B64.encodeToString(hmac(signingInput));
        } catch (Exception ex) {
            throw new IllegalStateException("无法签发 JWT", ex);
        }
    }

    private byte[] hmac(String input) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        byte[] key = properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8);
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(input.getBytes(StandardCharsets.US_ASCII));
    }

    public static class JwtException extends RuntimeException {
        public JwtException(String message) {
            super(message);
        }
    }
}
