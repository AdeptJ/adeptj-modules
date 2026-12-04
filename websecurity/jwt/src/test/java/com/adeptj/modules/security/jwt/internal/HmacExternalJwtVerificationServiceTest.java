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

package com.adeptj.modules.security.jwt.internal;

import com.adeptj.modules.security.jwt.ExternalJwtVerificationService;
import com.adeptj.modules.security.jwt.JwtClaims;
import com.adeptj.modules.security.jwt.JwtTestKeys;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.MacAlgorithm;
import io.jsonwebtoken.security.WeakKeyException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link HmacExternalJwtVerificationService}.
 *
 * <p>The configured HMAC key is a plain String in the metatype, and the component turns it into a
 * jjwt key with {@code Keys.hmacShaKeyFor(secret.getBytes(UTF_8))}. Everything below uses that same
 * derivation, and every rejection asserts the {@code null} contract of
 * {@link ExternalJwtVerificationService#verifyJwt(String)}.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("HmacExternalJwtVerificationService")
class HmacExternalJwtVerificationServiceTest {

    private static final Instant REFERENCE = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    /**
     * 48 ASCII characters, so the UTF-8 bytes are 384 bits and jjwt derives an HmacSHA384 key.
     */
    private static final String SECRET = JwtTestKeys.hmacSecret(48);

    private static final String ANOTHER_SECRET = JwtTestKeys.hmacSecret(48).replace('a', 'z');

    @Mock
    private HmacExternalJwtVerificationService.HmacExternalJwtConfig config;

    private HmacExternalJwtVerificationService activate(String hmacKey) {
        when(config.hmac_key()).thenReturn(hmacKey);
        when(config.log_jwt_verification_exception_trace()).thenReturn(false);
        return new HmacExternalJwtVerificationService(config);
    }

    private static SecretKey keyOf(String secret) {
        return JwtTestKeys.hmacKeyFromSecret(secret);
    }

    private static String signedWith(String secret, String subject) {
        return Jwts.builder()
                .subject(subject)
                .issuer("external-idp")
                .audience().add("adeptj").and()
                .id("jti-7")
                .issuedAt(Date.from(REFERENCE))
                .expiration(Date.from(REFERENCE.plusSeconds(600)))
                .claim("scope", "read")
                .signWith(keyOf(secret), Jwts.SIG.HS256)
                .compact();
    }

    @Nested
    @DisplayName("accepting tokens")
    class Accepting {

        @Test
        @DisplayName("a token signed with the configured key carries every claim through")
        void verifiesAndPropagatesClaims() {
            HmacExternalJwtVerificationService service = activate(SECRET);

            JwtClaims claims = service.verifyJwt(signedWith(SECRET, "rakesh"));

            assertNotNull(claims);
            assertFalse(claims.isExpired());
            assertEquals("rakesh", claims.getSubject());
            assertEquals("external-idp", claims.getIssuer());
            assertEquals("jti-7", claims.getId());
            assertEquals("read", claims.getClaim("scope"));
            assertEquals(Set.of("adeptj"), claims.getClaim("aud"));
            assertEquals(REFERENCE.plusSeconds(600).getEpochSecond(), claims.getClaim("exp"));
        }

        @Test
        @DisplayName("a longer configured key accepts the stronger HMAC algorithms too")
        void acceptsEveryHmacSizeTheKeyAllows() {
            String secret = JwtTestKeys.hmacSecret(64);
            HmacExternalJwtVerificationService service = activate(secret);

            for (MacAlgorithm algorithm : new MacAlgorithm[]{Jwts.SIG.HS256, Jwts.SIG.HS384, Jwts.SIG.HS512}) {
                String jwt = Jwts.builder().subject("rakesh")
                        .signWith(keyOf(secret), algorithm).compact();

                JwtClaims claims = service.verifyJwt(jwt);

                assertNotNull(claims, algorithm.getId() + " must verify");
                assertEquals("rakesh", claims.getSubject());
            }
        }
    }

    @Nested
    @DisplayName("rejecting tokens")
    class Rejecting {

        @Test
        @DisplayName("a token signed with a different secret is rejected")
        void wrongSecret() {
            HmacExternalJwtVerificationService service = activate(SECRET);

            assertNull(service.verifyJwt(signedWith(ANOTHER_SECRET, "attacker")));
        }

        @Test
        @DisplayName("a re-signed payload is rejected")
        void tamperedPayload() {
            HmacExternalJwtVerificationService service = activate(SECRET);
            String jwt = signedWith(SECRET, "rakesh");
            String[] parts = jwt.split("\\.");
            String forged = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("{\"sub\":\"attacker\"}".getBytes(StandardCharsets.UTF_8));

            assertNull(service.verifyJwt(parts[0] + "." + forged + "." + parts[2]));
        }

        @Test
        @DisplayName("an expired token is returned flagged, not accepted silently")
        void expiredToken() {
            HmacExternalJwtVerificationService service = activate(SECRET);
            String jwt = Jwts.builder().subject("rakesh")
                    .expiration(Date.from(REFERENCE.minusSeconds(600)))
                    .signWith(keyOf(SECRET), Jwts.SIG.HS256).compact();

            JwtClaims claims = service.verifyJwt(jwt);

            assertNotNull(claims);
            assertTrue(claims.isExpired());
            assertEquals("rakesh", claims.getSubject());
        }

        @Test
        @DisplayName("an unsigned alg none token is rejected")
        void unsignedToken() {
            HmacExternalJwtVerificationService service = activate(SECRET);

            assertNull(service.verifyJwt(Jwts.builder().subject("attacker").compact()));
        }

        @Test
        @DisplayName("an RSA signed token is rejected by the HMAC service")
        void asymmetricToken() {
            HmacExternalJwtVerificationService service = activate(SECRET);
            JwtTestKeys.RsaKeys rsa = JwtTestKeys.rsaKeys();

            String jwt = Jwts.builder().subject("attacker").signWith(rsa.privateKey(), Jwts.SIG.RS256).compact();

            assertNull(service.verifyJwt(jwt));
        }

        @Test
        @DisplayName("an HS512 token cannot be pushed onto a 256 bit configured key")
        void hmacAlgorithmDowngrade() {
            HmacExternalJwtVerificationService service = activate(JwtTestKeys.hmacSecret(32));
            String jwt = Jwts.builder().subject("attacker")
                    .signWith(keyOf(JwtTestKeys.hmacSecret(64)), Jwts.SIG.HS512).compact();

            assertNull(service.verifyJwt(jwt));
        }

        @ParameterizedTest(name = "malformed input [{0}] is rejected")
        @ValueSource(strings = {"", " ", "not-a-jwt", "a.b", "a.b.c.d", "###"})
        void malformedToken(String jwt) {
            HmacExternalJwtVerificationService service = activate(SECRET);

            assertNull(service.verifyJwt(jwt));
        }

        @Test
        @DisplayName("a null token is rejected")
        void nullToken() {
            HmacExternalJwtVerificationService service = activate(SECRET);

            assertNull(service.verifyJwt(null));
        }
    }

    @Nested
    @DisplayName("activation")
    class Activation {

        @Test
        @DisplayName("both configuration entries are read")
        void readsTheConfiguration() {
            activate(SECRET);

            verify(config).hmac_key();
            verify(config).log_jwt_verification_exception_trace();
        }

        @Test
        @DisplayName("a configured key shorter than 256 bits fails activation")
        void keyTooShort() {
            when(config.hmac_key()).thenReturn(JwtTestKeys.hmacSecret(31));

            WeakKeyException thrown = assertThrows(WeakKeyException.class,
                    () -> new HmacExternalJwtVerificationService(config));
            assertTrue(thrown.getMessage().contains("248 bits"), thrown.getMessage());
        }

        @ParameterizedTest(name = "configured key [{0}] fails activation")
        @ValueSource(strings = {"", " ", "too-short"})
        void blankKey(String hmacKey) {
            when(config.hmac_key()).thenReturn(hmacKey);

            assertThrows(WeakKeyException.class, () -> new HmacExternalJwtVerificationService(config));
        }

        @Test
        @DisplayName("exception tracing can be switched on without changing the outcome")
        void traceLoggingFlag() {
            when(config.hmac_key()).thenReturn(SECRET);
            when(config.log_jwt_verification_exception_trace()).thenReturn(true);
            HmacExternalJwtVerificationService service = new HmacExternalJwtVerificationService(config);

            assertNull(service.verifyJwt("not-a-jwt"));
        }
    }
}
