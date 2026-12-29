package com.college.events.service;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.college.events.model.AuthUser;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * Creates and checks JWT (JSON Web Token) login tokens.
 *
 * A JWT is a signed text: header.payload.signature. The payload holds the user id, name
 * and role. Nobody can change the payload without knowing our secret, because the
 * signature would no longer match.
 *
 * On logout the token id (jti) is stored in a "revoked" list so the token stops working
 * immediately, even though it has not expired yet.
 */
@Service
public class JwtService {

    public static final String COOKIE_NAME = "EVENT_TOKEN";

    private final SecretKey key;
    private final long expiryMillis;
    private final Map<String, Long> revoked = new ConcurrentHashMap<>();   // jti -> expiry time

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.expiry-minutes:120}") long expiryMinutes) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 characters long");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expiryMillis = expiryMinutes * 60 * 1000;
    }

    public String createToken(AuthUser user) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(String.valueOf(user.id()))
                .claim("name", user.name())
                .claim("role", user.role())
                .issuedAt(new Date(now))
                .expiration(new Date(now + expiryMillis))
                .signWith(key)
                .compact();
    }

    /** Returns the user inside a valid token, or null if the token is missing / fake / expired / revoked. */
    public AuthUser parse(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (revoked.containsKey(claims.getId())) {
                return null;
            }
            return new AuthUser(Integer.valueOf(claims.getSubject()),
                    claims.get("name", String.class),
                    claims.get("role", String.class));
        } catch (JwtException | IllegalArgumentException e) {
            return null;   // invalid token -> treat as "not logged in"
        }
    }

    /** Called on logout: the token can not be used again. */
    public void revoke(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            revoked.put(claims.getId(), claims.getExpiration().getTime());
        } catch (JwtException | IllegalArgumentException e) {
            return;   // already invalid, nothing to revoke
        }
        // tidy up: forget revoked tokens that would have expired anyway
        long now = System.currentTimeMillis();
        revoked.values().removeIf(expiry -> expiry < now);
    }

    public long expirySeconds() {
        return expiryMillis / 1000;
    }
}
