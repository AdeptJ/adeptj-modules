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

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.jackson.io.JacksonSerializer;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.MacAlgorithm;
import io.jsonwebtoken.security.SignatureAlgorithm;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JwtVerifier}.
 *
 * <p>The verifier swallows every {@code JwtException} / {@code IllegalArgumentException} and returns
 * {@code null}, so the negative cases below assert exactly that: a rejected token is a {@code null}
 * {@link JwtClaims}, never a partially trusted one. Expired tokens are the documented exception:
 * they come back with the claims attached and {@link JwtClaims#isExpired()} set.</p>
 */
@DisplayName("JwtVerifier")
class JwtVerifierTest {

    private static final Instant REFERENCE = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    private static final SecretKey HMAC_KEY = JwtTestKeys.hmacKey(256);

    private static final SecretKey ANOTHER_HMAC_KEY = JwtTestKeys.hmacKey(256);

    private static final SecretKey HMAC_512_KEY = JwtTestKeys.hmacKey(512);

    private static final JwtTestKeys.RsaKeys RSA = JwtTestKeys.rsaKeys();

    private static final JwtVerifier HMAC_VERIFIER = new JwtVerifier(HMAC_KEY, false);

    private static final JwtVerifier RSA_VERIFIER = new JwtVerifier(RSA.publicKey(), false);

    private static final JwtVerifier VERBOSE_VERIFIER = new JwtVerifier(HMAC_KEY, true);

    private static String hmacToken(SecretKey key, String subject) {
        return Jwts.builder()
                .subject(subject)
                .issuedAt(Date.from(REFERENCE))
                .expiration(Date.from(REFERENCE.plusSeconds(600)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    private static String rsaToken(String subject, SignatureAlgorithm algorithm) {
        return Jwts.builder()
                .subject(subject)
                .issuedAt(Date.from(REFERENCE))
                .expiration(Date.from(REFERENCE.plusSeconds(600)))
                .signWith(RSA.privateKey(), algorithm)
                .compact();
    }

    private static String withoutSignature(String jwt) {
        int lastDot = jwt.lastIndexOf('.');
        return jwt.substring(0, lastDot + 1);
    }

    @Nested
    @DisplayName("HMAC round trip")
    class HmacRoundTrip {

        @Test
        @DisplayName("a token signed with the configured key verifies and carries every claim")
        void propagatesAllClaims() {
            String jwt = Jwts.builder()
                    .header().add("typ", "JWT").and()
                    .subject("rakesh")
                    .issuer("AdeptJ Runtime")
                    .audience().add("adeptj-audience").and()
                    .id("jti-42")
                    .issuedAt(Date.from(REFERENCE))
                    .expiration(Date.from(REFERENCE.plusSeconds(600)))
                    .notBefore(Date.from(REFERENCE.minusSeconds(30)))
                    .claim("role", "admin")
                    .signWith(HMAC_KEY, Jwts.SIG.HS256)
                    .json(new JacksonSerializer<Map<String, ?>>())
                    .compact();

            JwtClaims claims = HMAC_VERIFIER.verify(jwt);

            assertNotNull(claims);
            assertFalse(claims.isExpired());
            assertEquals("rakesh", claims.getSubject());
            assertEquals("AdeptJ Runtime", claims.getIssuer());
            assertEquals("jti-42", claims.getId());
            assertEquals("admin", claims.getClaim("role"));
            assertEquals(REFERENCE.getEpochSecond(), claims.getClaim("iat"));
            assertEquals(REFERENCE.plusSeconds(600).getEpochSecond(), claims.getClaim("exp"));
            assertEquals(REFERENCE.minusSeconds(30).getEpochSecond(), claims.getClaim("nbf"));
            assertTrue(claims.asMap().containsKey("aud"));
        }

        @ParameterizedTest(name = "{0} signed token verifies with the shared secret")
        @CsvSource({"HS256, 256", "HS384, 384", "HS512, 512"})
        void everyRoundsWithItsOwnKey(String algorithm, int keyBits) {
            SecretKey key = JwtTestKeys.hmacKey(keyBits);
            JwtVerifier verifier = new JwtVerifier(key, false);
            String jwt = Jwts.builder().subject("rakesh").signWith(key, macAlgorithm(algorithm)).compact();

            JwtClaims claims = verifier.verify(jwt);

            assertNotNull(claims);
            assertEquals("rakesh", claims.getSubject());
        }

        @Test
        @DisplayName("a token with an empty payload is rejected, jjwt requires at least one claim")
        void rejectsClaimsLessToken() {
            String jwt = Jwts.builder().signWith(HMAC_KEY, Jwts.SIG.HS256).compact();

            assertNull(HMAC_VERIFIER.verify(jwt));
        }
    }

    @Nested
    @DisplayName("RSA round trip")
    class RsaRoundTrip {

        @ParameterizedTest(name = "{0} signed token verifies with the public key")
        @CsvSource({"RS256", "RS384", "RS512"})
        void verifiesRsaSignedToken(String algorithm) {
            JwtClaims claims = RSA_VERIFIER.verify(rsaToken("rakesh", rsaAlgorithm(algorithm)));

            assertNotNull(claims);
            assertEquals("rakesh", claims.getSubject());
        }

        @Test
        @DisplayName("a public key rebuilt from PEM text verifies the same tokens")
        void verifiesWithPemRebuiltKey() {
            JwtVerifier verifier = new JwtVerifier(JwtKeys.createVerificationKey(RSA.publicKeyPem()), false);

            JwtClaims claims = verifier.verify(rsaToken("rakesh", Jwts.SIG.RS256));

            assertNotNull(claims);
            assertEquals("rakesh", claims.getSubject());
        }

        @Test
        @DisplayName("the same verifier instance is reusable across tokens")
        void verifierIsReusable() {
            assertEquals("one", RSA_VERIFIER.verify(rsaToken("one", Jwts.SIG.RS256)).getSubject());
            assertEquals("two", RSA_VERIFIER.verify(rsaToken("two", Jwts.SIG.RS256)).getSubject());
        }
    }

    @Nested
    @DisplayName("time based claims")
    class TimedClaims {

        @Test
        @DisplayName("an expired token comes back flagged as expired, claims intact")
        void expiredToken() {
            String jwt = Jwts.builder()
                    .subject("rakesh")
                    .issuedAt(Date.from(REFERENCE.minusSeconds(1200)))
                    .expiration(Date.from(REFERENCE.minusSeconds(600)))
                    .signWith(HMAC_KEY, Jwts.SIG.HS256)
                    .compact();

            JwtClaims claims = HMAC_VERIFIER.verify(jwt);

            assertNotNull(claims);
            assertTrue(claims.isExpired());
            assertEquals("rakesh", claims.getSubject());
        }

        @Test
        @DisplayName("the same happens when the exception trace is logged")
        void expiredTokenWithTraceLogging() {
            String jwt = Jwts.builder().subject("rakesh")
                    .expiration(Date.from(REFERENCE.minusSeconds(600)))
                    .signWith(HMAC_KEY, Jwts.SIG.HS256).compact();

            JwtClaims claims = VERBOSE_VERIFIER.verify(jwt);

            assertNotNull(claims);
            assertTrue(claims.isExpired());
        }

        @Test
        @DisplayName("a token that is not valid yet is rejected")
        void notYetValidToken() {
            String jwt = Jwts.builder()
                    .subject("rakesh")
                    .notBefore(Date.from(REFERENCE.plusSeconds(3600)))
                    .expiration(Date.from(REFERENCE.plusSeconds(7200)))
                    .signWith(HMAC_KEY, Jwts.SIG.HS256)
                    .compact();

            assertNull(HMAC_VERIFIER.verify(jwt));
        }

        @Test
        @DisplayName("expiry wins over a bad signature only after the signature check passed")
        void badSignatureIsCheckedBeforeExpiry() {
            String expiredAndForeign = Jwts.builder().subject("rakesh")
                    .expiration(Date.from(REFERENCE.minusSeconds(600)))
                    .signWith(ANOTHER_HMAC_KEY, Jwts.SIG.HS256).compact();

            // An untrusted token must not be reported as 'expired but otherwise fine'.
            assertNull(HMAC_VERIFIER.verify(expiredAndForeign));
        }
    }

    @Nested
    @DisplayName("rejected tokens")
    class Rejections {

        @Test
        @DisplayName("a token signed with a different secret is rejected")
        void wrongSigningKey() {
            assertNull(HMAC_VERIFIER.verify(hmacToken(ANOTHER_HMAC_KEY, "attacker")));
        }

        @Test
        @DisplayName("a token signed by another RSA key pair is rejected")
        void wrongRsaKeyPair() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair foreign = generator.generateKeyPair();
            String jwt = Jwts.builder().subject("attacker").signWith(foreign.getPrivate(), Jwts.SIG.RS256).compact();

            assertNull(RSA_VERIFIER.verify(jwt));
        }

        @Test
        @DisplayName("a re-signed payload is rejected")
        void tamperedPayload() {
            String jwt = hmacToken(HMAC_KEY, "rakesh");
            String[] parts = jwt.split("\\.");
            String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("{\"sub\":\"attacker\"}".getBytes(StandardCharsets.UTF_8));

            assertNull(HMAC_VERIFIER.verify(parts[0] + "." + forgedPayload + "." + parts[2]));
        }

        @Test
        @DisplayName("a swapped signature is rejected")
        void swappedSignature() {
            String jwt = hmacToken(HMAC_KEY, "rakesh");
            String foreign = hmacToken(ANOTHER_HMAC_KEY, "rakesh");
            String[] parts = jwt.split("\\.");

            assertNull(HMAC_VERIFIER.verify(parts[0] + "." + parts[1] + "." + foreign.split("\\.")[2]));
        }

        @Test
        @DisplayName("a rewritten alg header is rejected")
        void tamperedHeader() {
            String jwt = hmacToken(HMAC_KEY, "rakesh");
            String[] parts = jwt.split("\\.");
            String alg512Header = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("{\"alg\":\"HS512\"}".getBytes(StandardCharsets.UTF_8));

            assertNull(HMAC_VERIFIER.verify(alg512Header + "." + parts[1] + "." + parts[2]));
        }

        @Test
        @DisplayName("an empty signature segment is rejected")
        void emptySignature() {
            assertNull(HMAC_VERIFIER.verify(withoutSignature(hmacToken(HMAC_KEY, "rakesh"))));
        }

        @ParameterizedTest(name = "malformed input [{0}] is rejected")
        @ValueSource(strings = {"not-a-jwt", "a.b", "a.b.c.d", "....", "###", "eyJhbGciOiJIUzI1NiJ9",
                "eyJhbGciOiJIUzI1NiJ9..signature"})
        void malformedToken(String jwt) {
            assertNull(HMAC_VERIFIER.verify(jwt));
        }

        @ParameterizedTest(name = "blank input [{0}] is rejected")
        @ValueSource(strings = {"", " ", "   ", "\t"})
        void blankToken(String jwt) {
            assertNull(HMAC_VERIFIER.verify(jwt));
        }

        @Test
        @DisplayName("a null token is rejected instead of throwing")
        void nullToken() {
            assertNull(HMAC_VERIFIER.verify(null));
        }

        @Test
        @DisplayName("an unsigned alg none token is rejected")
        void unsignedToken() {
            String unsigned = Jwts.builder().subject("attacker").compact();

            assertNull(HMAC_VERIFIER.verify(unsigned));
            assertNull(RSA_VERIFIER.verify(unsigned));
        }

        @Test
        @DisplayName("an HS256 token forged from the RSA public key bytes is rejected")
        void hmacForgedFromPublicKey() {
            SecretKey forged = Keys.hmacShaKeyFor(RSA.publicKey().getEncoded());
            String jwt = Jwts.builder().subject("attacker").signWith(forged, Jwts.SIG.HS256).compact();

            assertNull(RSA_VERIFIER.verify(jwt));
        }

        @Test
        @DisplayName("an RSA signed token is not accepted by an HMAC verifier")
        void rsaTokenOnHmacVerifier() {
            assertNull(HMAC_VERIFIER.verify(rsaToken("attacker", Jwts.SIG.RS256)));
        }

        @Test
        @DisplayName("an HMAC token is not accepted by an RSA verifier")
        void hmacTokenOnRsaVerifier() {
            assertNull(RSA_VERIFIER.verify(hmacToken(HMAC_KEY, "attacker")));
        }

        @Test
        @DisplayName("an EC signed token is not accepted by an RSA verifier")
        void ecTokenOnRsaVerifier() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(256);
            KeyPair ec = generator.generateKeyPair();
            String jwt = Jwts.builder().subject("attacker").signWith(ec.getPrivate(), Jwts.SIG.ES256).compact();

            assertNull(RSA_VERIFIER.verify(jwt));
        }

        @Test
        @DisplayName("an HS512 token cannot be downgraded onto a 256 bit key")
        void oversizedRsaTokenOnShortHmacKey() {
            String jwt = Jwts.builder().subject("attacker").signWith(HMAC_512_KEY, Jwts.SIG.HS512).compact();

            assertNull(HMAC_VERIFIER.verify(jwt));
        }

        @Test
        @DisplayName("a verifier built on a truncated copy of the secret rejects the token")
        void truncatedVerificationKey() {
            byte[] truncated = Arrays.copyOf(HMAC_KEY.getEncoded(), HMAC_KEY.getEncoded().length - 1);
            JwtVerifier truncatedKeyVerifier = new JwtVerifier(new SecretKeySpec(truncated, "HmacSHA256"), false);

            assertNull(truncatedKeyVerifier.verify(hmacToken(HMAC_KEY, "attacker")));
        }
    }

    @Nested
    @DisplayName("issuer and audience are not enforced")
    class IssuerAndAudience {

        @Test
        @DisplayName("BUG: a token with an unexpected issuer still verifies")
        void unexpectedIssuerIsAccepted() {
            String jwt = Jwts.builder().subject("rakesh").issuer("evil-issuer")
                    .signWith(HMAC_KEY, Jwts.SIG.HS256).compact();

            JwtClaims claims = HMAC_VERIFIER.verify(jwt);

            assertNotNull(claims);
            assertEquals("evil-issuer", claims.getIssuer());
        }

        @Test
        @DisplayName("BUG: a token issued for another audience still verifies")
        void unexpectedAudienceIsAccepted() {
            String jwt = Jwts.builder().subject("rakesh").audience().add("other-service").and()
                    .signWith(HMAC_KEY, Jwts.SIG.HS256).compact();

            JwtClaims claims = HMAC_VERIFIER.verify(jwt);

            assertNotNull(claims);
            assertEquals(Set.of("other-service"), claims.getClaim("aud"));
        }

        @Test
        @DisplayName("a token without issuer or audience verifies as well")
        void missingIssuerAndAudienceIsAccepted() {
            assertNotNull(HMAC_VERIFIER.verify(hmacToken(HMAC_KEY, "rakesh")));
        }
    }

    @Test
    @DisplayName("a verification key that is neither PublicKey nor SecretKey fails loudly")
    void unknownVerificationKey() {
        Key privateKey = RSA.privateKey();
        JwtVerifier verifier = new JwtVerifier(privateKey, false);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> verifier.verify(rsaToken("rakesh", Jwts.SIG.RS256)));
        assertEquals("Unknown verification key!!", thrown.getMessage());
    }

    @Test
    @DisplayName("the logging flag changes nothing but the log output")
    void loggingFlagOnlyChangesLogging() {
        String jwt = "garbage";

        assertNull(HMAC_VERIFIER.verify(jwt));
        assertNull(VERBOSE_VERIFIER.verify(jwt));
    }

    private static MacAlgorithm macAlgorithm(String name) {
        return switch (name) {
            case "HS256" -> Jwts.SIG.HS256;
            case "HS384" -> Jwts.SIG.HS384;
            case "HS512" -> Jwts.SIG.HS512;
            default -> throw new IllegalArgumentException("Unsupported test algorithm: " + name);
        };
    }

    private static SignatureAlgorithm rsaAlgorithm(String name) {
        return switch (name) {
            case "RS256" -> Jwts.SIG.RS256;
            case "RS384" -> Jwts.SIG.RS384;
            case "RS512" -> Jwts.SIG.RS512;
            default -> throw new IllegalArgumentException("Unsupported test algorithm: " + name);
        };
    }
}
