/*
###############################################################################
#                                                                             #
#    Copyright 2016, AdeptJ (http://www.adeptj.com)                           #
#                                                                             #
#    Licensed under the Apache License, Version 2.0 (the "License");          #
#    you may not use this file except in compliance with the License.         #
#    You may obtain a copy of the License at                                  #
#                                                                             #
#        http://www.apache.org/licenses/LICENSE-2.0                           #
#                                                                             #
#    Unless required by applicable law or agreed to in writing, software      #
#    distributed under the License is distributed on an "AS IS" BASIS,        #
#    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. #
#    See the License for the specific language governing permissions and      #
#    limitations under the License.                                           #
#                                                                             #
###############################################################################
*/

package com.adeptj.modules.security.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JwtClaims}.
 *
 * <p>{@code JwtClaims} is a plain accessor wrapper, so its contract depends entirely on what the
 * caller puts in the backing map. The two nested groups below draw the line between a caller
 * supplied map (dates as {@code Date}, one audience as {@code String}) and the map jjwt hands back
 * after parsing a token, which uses the JWT wire types: {@code NumericDate} as {@code Long} and
 * {@code aud} as a {@code Set}.</p>
 */
@DisplayName("JwtClaims")
class JwtClaimsTest {

    private static final Instant NOW = Instant.ofEpochSecond(1_900_000_000L);

    /**
     * Whole second in the recent past, so that {@code nbf} and {@code iat} of the tokens built here
     * are already valid while {@code exp} still lies in the future: no sleeping involved.
     */
    private static final Instant REFERENCE = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    private static final SecretKey HMAC_KEY = JwtTestKeys.hmacKey(256);

    private static JwtClaims parsed;

    @BeforeAll
    static void parseOneTokenForAllAssertions() {
        String jwt = Jwts.builder()
                .subject("rakesh")
                .issuer("AdeptJ Runtime")
                .audience().add("adeptj-audience").and()
                .id("jti-42")
                .issuedAt(Date.from(REFERENCE))
                .expiration(Date.from(REFERENCE.plusSeconds(3600)))
                .notBefore(Date.from(REFERENCE.minusSeconds(60)))
                .claim("role", "admin")
                .signWith(HMAC_KEY, Jwts.SIG.HS256)
                .compact();
        parsed = new JwtClaims(Jwts.parser().verifyWith(HMAC_KEY).build().parseSignedClaims(jwt).getPayload());
    }

    @Nested
    @DisplayName("over a caller supplied map")
    class CallerSuppliedMap {

        @Test
        @DisplayName("asMap is the very map that was passed to the constructor")
        void asMapIsTheBackingMap() {
            Map<String, Object> claims = Map.of("sub", "rakesh");
            assertSame(claims, new JwtClaims(claims).asMap());
        }

        @Test
        @DisplayName("all registered claim accessors read their own key")
        void readsStandardClaims() {
            Date expiration = Date.from(NOW.plusSeconds(600));
            Map<String, Object> claims = new HashMap<>();
            claims.put("sub", "rakesh");
            claims.put("iss", "AdeptJ Runtime");
            claims.put("aud", "adeptj-audience");
            claims.put("exp", expiration);
            claims.put("jti", "jti-42");
            claims.put("role", "admin");

            JwtClaims jwtClaims = new JwtClaims(claims);

            assertEquals("rakesh", jwtClaims.getSubject());
            assertEquals("AdeptJ Runtime", jwtClaims.getIssuer());
            assertEquals("adeptj-audience", jwtClaims.getAudience());
            assertEquals(expiration, jwtClaims.getExpiration());
            assertEquals("jti-42", jwtClaims.getId());
            assertEquals("admin", jwtClaims.getClaim("role"));
        }

        @Test
        @DisplayName("absent claims come back as null instead of throwing")
        void absentClaimsAreNull() {
            JwtClaims jwtClaims = new JwtClaims(Map.of("custom", "value"));

            assertNull(jwtClaims.getSubject());
            assertNull(jwtClaims.getIssuer());
            assertNull(jwtClaims.getAudience());
            assertNull(jwtClaims.getExpiration());
            assertNull(jwtClaims.getId());
            assertNull(jwtClaims.getClaim("nothing-here"));
        }

        @Test
        @DisplayName("expired defaults to false and can be flipped both ways")
        void expiredFlag() {
            JwtClaims jwtClaims = new JwtClaims(Map.of());

            assertFalse(jwtClaims.isExpired());
            jwtClaims.setExpired(true);
            assertTrue(jwtClaims.isExpired());
            jwtClaims.setExpired(false);
            assertFalse(jwtClaims.isExpired());
        }

        @Test
        @DisplayName("the constructor keeps whatever it is given, even null")
        @SuppressWarnings("DataFlowIssue")
        void nullMapIsNotRejected() {
            JwtClaims jwtClaims = new JwtClaims(null);

            assertNull(jwtClaims.asMap());
            assertThrows(NullPointerException.class, jwtClaims::getSubject);
        }
    }

    @Nested
    @DisplayName("over claims parsed by jjwt")
    class ParsedClaims {

        @Test
        @DisplayName("String claims are propagated unchanged")
        void stringClaims() {
            assertEquals("rakesh", parsed.getSubject());
            assertEquals("AdeptJ Runtime", parsed.getIssuer());
            assertEquals("jti-42", parsed.getId());
            assertEquals("admin", parsed.getClaim("role"));
        }

        @Test
        @DisplayName("the payload map exposes the raw JWT types")
        void numericDatesAreLongs() {
            Map<String, Object> claims = parsed.asMap();

            assertEquals(REFERENCE.getEpochSecond(), claims.get("iat"));
            assertEquals(REFERENCE.getEpochSecond() + 3600, claims.get("exp"));
            assertEquals(REFERENCE.minusSeconds(60).getEpochSecond(), claims.get("nbf"));
            assertSame(Long.class, claims.get("exp").getClass());
        }

        @Test
        @DisplayName("aud is a Set on the wire even for a single audience")
        void audienceIsASet() {
            assertEquals(Set.of("adeptj-audience"), parsed.getClaim("aud"));
            assertEquals(LinkedHashSet.class, parsed.asMap().get("aud").getClass());
        }

        @Test
        @DisplayName("BUG: getExpiration() throws ClassCastException for parsed tokens")
        void expirationIsNotADate() {
            // JwtClaims casts the raw 'exp' value to java.util.Date, but the JWT wire format stores
            // NumericDate as seconds. jjwt's own accessor (below) does the conversion correctly.
            ClassCastException thrown = assertThrows(ClassCastException.class, parsed::getExpiration);
            assertTrue(thrown.getMessage().contains("java.lang.Long"), thrown.getMessage());

            Claims wire = (Claims) parsed.asMap();
            assertEquals(Date.from(REFERENCE.plusSeconds(3600)), wire.getExpiration());
        }

        @Test
        @DisplayName("BUG: getAudience() throws ClassCastException for parsed tokens")
        void audienceIsNotAString() {
            ClassCastException thrown = assertThrows(ClassCastException.class, parsed::getAudience);
            assertTrue(thrown.getMessage().contains("java.util.LinkedHashSet"), thrown.getMessage());

            Claims wire = (Claims) parsed.asMap();
            assertEquals(Set.of("adeptj-audience"), wire.getAudience());
        }

        @Test
        @DisplayName("an expired token keeps its claims, with the wire format exp")
        void expiredTokenKeepsClaims() {
            Instant expiry = REFERENCE.minusSeconds(600);
            String jwt = Jwts.builder()
                    .subject("rakesh")
                    .expiration(Date.from(expiry))
                    .signWith(HMAC_KEY, Jwts.SIG.HS256)
                    .compact();

            ExpiredJwtException thrown = assertThrows(ExpiredJwtException.class,
                    () -> Jwts.parser().verifyWith(HMAC_KEY).build().parseSignedClaims(jwt));

            JwtClaims claims = new JwtClaims(thrown.getClaims());
            claims.setExpired(true);

            assertTrue(claims.isExpired());
            assertEquals("rakesh", claims.getSubject());
            assertEquals(expiry.getEpochSecond(), claims.getClaim("exp"));
        }
    }

    @Test
    @DisplayName("the wrapper is a view: later map writes are visible through the accessors")
    void wrapperIsALiveView() {
        Map<String, Object> claims = new HashMap<>();
        JwtClaims jwtClaims = new JwtClaims(claims);

        assertNull(jwtClaims.getSubject());
        claims.put("sub", "written-later");
        assertEquals("written-later", jwtClaims.getSubject());
    }

    @Test
    @DisplayName("Keys used by the test match the ones the production code reads")
    void claimNamesMatchJjwt() {
        assertEquals("sub", Claims.SUBJECT);
        assertEquals("iss", Claims.ISSUER);
        assertEquals("aud", Claims.AUDIENCE);
        assertEquals("exp", Claims.EXPIRATION);
        assertEquals("nbf", Claims.NOT_BEFORE);
        assertEquals("iat", Claims.ISSUED_AT);
        assertEquals("jti", Claims.ID);
    }

    @Test
    @DisplayName("the shared HMAC key is a 256 bit HmacSHA256 key")
    void hmacKeyMaterial() {
        assertEquals("HmacSHA256", HMAC_KEY.getAlgorithm());
        assertEquals(32, HMAC_KEY.getEncoded().length);
        assertArrayEquals(HMAC_KEY.getEncoded(), Keys.hmacShaKeyFor(HMAC_KEY.getEncoded()).getEncoded());
    }
}
