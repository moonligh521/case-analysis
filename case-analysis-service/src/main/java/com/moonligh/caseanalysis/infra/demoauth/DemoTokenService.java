package com.moonligh.caseanalysis.infra.demoauth;

import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 演示登录令牌。密钥只从配置读取，长度不足时拒绝启动。 */
@Component
public class DemoTokenService {

    private final String secret;
    private final long ttlSeconds;

    public DemoTokenService(
            @Value("${legal-ai.demo-auth.secret:change-demo-secret-before-production}") String secret,
            @Value("${legal-ai.demo-auth.ttl-seconds:28800}") long ttlSeconds) {
        this.secret = secret;
        this.ttlSeconds = ttlSeconds;
    }

    @PostConstruct
    void validate() {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("必须配置至少 32 字符的 legal-ai.demo-auth.secret");
        }
    }

    public String issue(String tenant, String user) {
        long exp = Instant.now().getEpochSecond() + ttlSeconds;
        String payload = encode(tenant + "|" + user + "|" + exp);
        return payload + "." + sign(payload);
    }

    public String[] verify(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 2 || !sign(parts[0]).equals(parts[1])) {
                return null;
            }
            String[] claims = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8).split("\\|");
            if (claims.length == 3 && Long.parseLong(claims[2]) >= Instant.now().getEpochSecond()) {
                return claims;
            }
            return null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return encode(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String encode(String value) {
        return encode(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String encode(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }
}
