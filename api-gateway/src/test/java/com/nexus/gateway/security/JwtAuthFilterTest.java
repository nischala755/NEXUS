package com.nexus.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

class JwtAuthFilterTest {

    private static final String SECRET =
            "bWluaW11bS0zMi1ieXRlLW5leHVzLWp3dC1oc21hYy1zZWNyZXQ=";

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validTokenPassesAndSetsAuthentication() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(SECRET);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/infer");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.addHeader("Authorization", "Bearer " + token(Instant.now().plusSeconds(60)));

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(200, response.getStatus());
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("user-1", SecurityContextHolder.getContext().getAuthentication().getName());
    }

    @Test
    void expiredTokenReturnsUnauthorized() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(SECRET);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/infer");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.addHeader("Authorization", "Bearer " + token(Instant.now().minusSeconds(60)));

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertEquals("{\"error\":\"invalid_token\"}", response.getContentAsString());
    }

    @Test
    void missingTokenReturnsUnauthorized() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(SECRET);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/infer");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertEquals("{\"error\":\"missing_token\"}", response.getContentAsString());
    }

    private String token(Instant expiration) {
        SecretKey key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET));
        return Jwts.builder()
                .subject("user-1")
                .expiration(Date.from(expiration))
                .signWith(key)
                .compact();
    }
}
