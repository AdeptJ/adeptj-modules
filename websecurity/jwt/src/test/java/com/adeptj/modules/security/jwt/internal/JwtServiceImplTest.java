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

import com.adeptj.modules.security.jwt.JwtClaims;
import com.adeptj.modules.security.jwt.JwtKeyInitializationException;
import com.adeptj.modules.security.jwt.JwtTestKeys;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JwtServiceImpl}.
 *
 * <p>{@link JwtConfig} is an annotation, which means it is also an interface and Mockito can supply
 * the whole OSGi metatype configuration: no ConfigurationAdmin, no file and no framework. The RSA
 * material is generated once per test class, so the tokens produced here are checked against the
 * very public key the configuration advertises.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("JwtServiceImpl")
class JwtServiceImplTest {

    private static final String DEFAULT_ISSUER = "AdeptJ Runtime";

    private static final String[] DEFAULT_MANDATORY_CLAIMS = {"sub", "iss", "jti", "iat", "exp"};

    private static final long EXPIRATION_MINUTES = 60L;

    private static final Instant REFERENCE = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    private static final JwtTestKeys.RsaKeys RSA = JwtTestKeys.rsaKeys();

    @Mock
    private JwtConfig config;

    private JwtServiceImpl activate(String signatureAlgorithm, String privateKeyPem, String privateKeyPassword,
                                    String publicKeyPem, String defaultIssuer, long expirationMinutes,
                                    String[] mandatoryClaims) {
        when(config.signature_algorithm()).thenReturn(signatureAlgorithm);
        when(config.private_key()).thenReturn(privateKeyPem);
        when(config.private_key_password()).thenReturn(privateKeyPassword);
        when(config.public_key()).thenReturn(publicKeyPem);
        when(config.default_issuer()).thenReturn(defaultIssuer);
        when(config.expiration_time()).thenReturn(expirationMinutes);
        when(config.log_jwt_verification_exception_trace()).thenReturn(false);
        when(config.mandatory_claims()).thenReturn(mandatoryClaims);
        return new JwtServiceImpl(config);
    }

    private JwtServiceImpl activateRsa(String signatureAlgorithm) {
        return activate(signatureAlgorithm, RSA.privateKeyPem(), "", RSA.publicKeyPem(),
                DEFAULT_ISSUER, EXPIRATION_MINUTES, DEFAULT_MANDATORY_CLAIMS);
    }

    /**
     * Everything the constructor reads before it touches the verification key, for the activation
     * failures that never get that far.
     */
    private void stubUpToTheSigningKey(String privateKeyPem) {
        when(config.signature_algorithm()).thenReturn("RS256");
        when(config.private_key()).thenReturn(privateKeyPem);
        when(config.private_key_password()).thenReturn("");
        when(config.default_issuer()).thenReturn(DEFAULT_ISSUER);
        when(config.expiration_time()).thenReturn(EXPIRATION_MINUTES);
        when(config.mandatory_claims()).thenReturn(DEFAULT_MANDATORY_CLAIMS);
    }

    private static Jws<Claims> parseWithTestPublicKey(String jwt) {
        return Jwts.parser().verifyWith(RSA.publicKey()).build().parseSignedClaims(jwt);
    }

    @Nested
    @DisplayName("#createJwt(String, Map)")
    class CreateJwtForSubject {

        @Test
        @DisplayName("the created token verifies with the configured public key")
        void roundTrip() {
            JwtServiceImpl service = activateRsa("RS256");

            String jwt = service.createJwt("rakesh", Map.of("role", "admin"));

            JwtClaims claims = service.verifyJwt(jwt);

            assertNotNull(claims);
            assertFalse(claims.isExpired());
            assertEquals("rakesh", claims.getSubject());
            assertEquals(DEFAULT_ISSUER, claims.getIssuer());
            assertEquals("admin", claims.getClaim("role"));
        }

        @ParameterizedTest(name = "signature_algorithm={0} ends up in the header")
        @CsvSource({"RS256", "RS384", "RS512"})
        void writesTheHeader(String algorithm) {
            JwtServiceImpl service = activateRsa(algorithm);

            Jws<Claims> jws = parseWithTestPublicKey(service.createJwt("rakesh", Map.of("role", "admin")));

            assertEquals("JWT", jws.getHeader().get("typ"));
            assertEquals(algorithm, jws.getHeader().get("alg"));
        }

        @ParameterizedTest(name = "expiration_time={0} minutes puts exp exactly {1} seconds after iat")
        @CsvSource({"60, 3600", "720, 43200", "1440, 86400"})
        void expiryIsDerivedFromTheConfiguredDuration(long expirationMinutes, long expectedOffset) {
            JwtServiceImpl service = activate("RS256", RSA.privateKeyPem(), "", RSA.publicKeyPem(),
                    DEFAULT_ISSUER, expirationMinutes, DEFAULT_MANDATORY_CLAIMS);

            JwtClaims claims = service.verifyJwt(service.createJwt("rakesh", Map.of("role", "admin")));

            long issuedAt = (Long) claims.getClaim("iat");
            long expiration = (Long) claims.getClaim("exp");
            assertEquals(expectedOffset, expiration - issuedAt);
            assertTrue(expiration > REFERENCE.getEpochSecond(), "exp must lie in the future");
        }

        @Test
        @DisplayName("a caller supplied sub claim wins over the subject argument")
        void claimsMayOverrideTheSubject() {
            JwtServiceImpl service = activateRsa("RS256");

            JwtClaims claims = service.verifyJwt(service.createJwt("rakesh", Map.of("sub", "from-claims")));

            assertEquals("from-claims", claims.getSubject());
        }

        @Test
        @DisplayName("a caller supplied iss claim wins over the default issuer")
        void callerIssuerWins() {
            JwtServiceImpl service = activateRsa("RS256");

            JwtClaims claims = service.verifyJwt(service.createJwt("rakesh", Map.of("iss", "Custom Issuer")));

            assertEquals("Custom Issuer", claims.getIssuer());
        }

        @Test
        @DisplayName("a non String iss claim is refused by jjwt before anything is signed")
        void nonStringIssuerClaim() {
            JwtServiceImpl service = activateRsa("RS256");
            Map<String, Object> claims = new HashMap<>();
            claims.put("iss", 42);

            // JwtUtil.assertClaims lets a non String through, so it is jjwt that rejects it here
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.createJwt("rakesh", claims));
            assertTrue(thrown.getMessage().contains("Unsupported value type"), thrown.getMessage());
        }

        @Test
        @DisplayName("iat and exp supplied by the caller are replaced by the computed ones")
        void timingClaimsAreOwnedByTheService() {
            JwtServiceImpl service = activateRsa("RS256");
            Map<String, Object> claims = new HashMap<>();
            claims.put("exp", Date.from(REFERENCE.minusSeconds(86400)));
            claims.put("iat", Date.from(REFERENCE.minusSeconds(86400)));

            JwtClaims result = service.verifyJwt(service.createJwt("rakesh", claims));

            assertNotNull(result);
            assertFalse(result.isExpired());
            assertEquals(3600L, (Long) result.getClaim("exp") - (Long) result.getClaim("iat"));
        }

        @Test
        @DisplayName("jti is generated as a UUID when the caller does not pass one")
        void generatesTheId() {
            JwtServiceImpl service = activateRsa("RS256");

            JwtClaims first = service.verifyJwt(service.createJwt("rakesh", Map.of("role", "admin")));
            JwtClaims second = service.verifyJwt(service.createJwt("rakesh", Map.of("role", "admin")));

            String id = first.getId();
            assertNotNull(id);
            assertEquals(36, id.length());
            assertDoesNotThrow(() -> UUID.fromString(id));
            assertFalse(id.equals(second.getId()), "every token gets its own jti");
        }

        @Test
        @DisplayName("a caller supplied jti is kept")
        void keepsTheCallerId() {
            JwtServiceImpl service = activateRsa("RS256");

            JwtClaims claims = service.verifyJwt(service.createJwt("rakesh", Map.of("jti", "my-jti")));

            assertEquals("my-jti", claims.getId());
        }

        @Test
        @DisplayName("a blank subject is rejected")
        void blankSubject() {
            JwtServiceImpl service = activateRsa("RS256");

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.createJwt(" ", Map.of("role", "admin")));
            assertEquals("Subject can't be blank!!", thrown.getMessage());
        }

        @Test
        @DisplayName("an empty claims map is rejected")
        void emptyClaims() {
            JwtServiceImpl service = activateRsa("RS256");

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.createJwt("rakesh", Map.of()));
            assertEquals("Claims map can't be null or empty!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a blank claim value is rejected before anything is signed")
        void blankClaimValue() {
            JwtServiceImpl service = activateRsa("RS256");
            Map<String, Object> claims = new HashMap<>();
            claims.put("role", "");

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.createJwt("rakesh", claims));
            assertEquals("role can't be blank!!", thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("#createJwt(Map)")
    class CreateJwtFromClaims {

        @Test
        @DisplayName("every claim the caller passes is signed verbatim")
        void signsTheGivenClaims() {
            JwtServiceImpl service = activateRsa("RS256");
            Map<String, Object> claims = new HashMap<>();
            claims.put("sub", "rakesh");
            claims.put("iss", "manual issuer");
            claims.put("jti", "manual-jti");
            claims.put("iat", Date.from(REFERENCE));
            claims.put("exp", Date.from(REFERENCE.plusSeconds(600)));
            claims.put("role", "admin");

            JwtClaims verified = service.verifyJwt(service.createJwt(claims));

            assertNotNull(verified);
            assertEquals("rakesh", verified.getSubject());
            assertEquals("manual issuer", verified.getIssuer());
            assertEquals("manual-jti", verified.getId());
            assertEquals("admin", verified.getClaim("role"));
            assertEquals(REFERENCE.plusSeconds(600).getEpochSecond(), verified.getClaim("exp"));
            assertFalse(verified.isExpired());
        }

        @Test
        @DisplayName("the mandatory claims are enforced by name")
        void enforcesMandatoryClaims() {
            JwtServiceImpl service = activateRsa("RS256");
            Map<String, Object> claims = new HashMap<>();
            claims.put("iss", "manual issuer");

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.createJwt(claims));
            assertEquals("JWT claim [sub] not found in claims map!!", thrown.getMessage());
        }

        @Test
        @DisplayName("only the claims listed in mandatory_claims are required")
        void honoursCustomMandatoryClaims() {
            JwtServiceImpl service = activate("RS256", RSA.privateKeyPem(), "", RSA.publicKeyPem(),
                    DEFAULT_ISSUER, EXPIRATION_MINUTES, new String[]{"name"});
            Map<String, Object> claims = new HashMap<>();
            claims.put("name", "AdeptJ");

            JwtClaims verified = service.verifyJwt(service.createJwt(claims));

            assertEquals("AdeptJ", verified.getClaim("name"));
            assertNull(verified.getSubject());
        }

        @Test
        @DisplayName("an already expired exp claim yields a token that verifies as expired")
        void expiredToken() {
            JwtServiceImpl service = activateRsa("RS256");
            Map<String, Object> claims = new HashMap<>();
            claims.put("sub", "rakesh");
            claims.put("iss", DEFAULT_ISSUER);
            claims.put("jti", "jti-1");
            claims.put("iat", Date.from(REFERENCE.minusSeconds(1200)));
            claims.put("exp", Date.from(REFERENCE.minusSeconds(600)));

            JwtClaims verified = service.verifyJwt(service.createJwt(claims));

            assertNotNull(verified);
            assertTrue(verified.isExpired());
            assertEquals("rakesh", verified.getSubject());
        }

        @Test
        @DisplayName("the default issuer is not applied to this overload")
        void noDefaultIssuer() {
            JwtServiceImpl service = activate("RS256", RSA.privateKeyPem(), "", RSA.publicKeyPem(),
                    DEFAULT_ISSUER, EXPIRATION_MINUTES, new String[]{"sub"});

            JwtClaims verified = service.verifyJwt(service.createJwt(Map.of("sub", "rakesh")));

            assertEquals("rakesh", verified.getSubject());
            assertNull(verified.getIssuer());
        }

        @Test
        @DisplayName("the typ header is written for this overload too")
        void writesTheTypHeader() {
            JwtServiceImpl service = activateRsa("RS256");

            String jwt = service.createJwt(Map.of("sub", "rakesh", "iss", "issuer", "jti", "jti-1",
                    "iat", Date.from(REFERENCE), "exp", Date.from(REFERENCE.plusSeconds(600))));

            assertEquals("JWT", parseWithTestPublicKey(jwt).getHeader().get("typ"));
        }
    }

    @Nested
    @DisplayName("#verifyJwt(String)")
    class VerifyJwt {

        @Test
        @DisplayName("a token signed by another key pair is rejected")
        void rejectsForeignToken() {
            JwtServiceImpl service = activateRsa("RS256");
            JwtTestKeys.RsaKeys foreign = JwtTestKeys.rsaKeys();
            String jwt = Jwts.builder().subject("attacker").signWith(foreign.privateKey(), Jwts.SIG.RS256).compact();

            assertNull(service.verifyJwt(jwt));
        }

        @Test
        @DisplayName("a malformed or absent token is rejected")
        void rejectsMalformedToken() {
            JwtServiceImpl service = activateRsa("RS256");

            assertNull(service.verifyJwt("not-a-jwt"));
            assertNull(service.verifyJwt(""));
            assertNull(service.verifyJwt(null));
        }

        @Test
        @DisplayName("a token signed with an HMAC secret is rejected")
        void rejectsHmacToken() {
            JwtServiceImpl service = activateRsa("RS256");
            String jwt = Jwts.builder().subject("attacker")
                    .signWith(JwtTestKeys.hmacKey(256), Jwts.SIG.HS256).compact();

            assertNull(service.verifyJwt(jwt));
        }

        @Test
        @DisplayName("verification really uses public_key, not the signing key")
        void usesConfiguredPublicKey() {
            JwtTestKeys.RsaKeys mismatched = JwtTestKeys.rsaKeys();
            JwtServiceImpl service = activate("RS256", RSA.privateKeyPem(), "", mismatched.publicKeyPem(),
                    DEFAULT_ISSUER, EXPIRATION_MINUTES, DEFAULT_MANDATORY_CLAIMS);

            String jwt = service.createJwt("rakesh", Map.of("role", "admin"));

            // the token is valid for the configured signing key pair, but the component looks the
            // other one up, so it is rejected
            assertNull(service.verifyJwt(jwt));
            assertEquals("rakesh", parseWithTestPublicKey(jwt).getPayload().getSubject());
        }

        @Test
        @DisplayName("a key pair mismatch activates quietly and rejects every token it mints")
        void mismatchedKeyPairActivatesQuietly() {
            JwtTestKeys.RsaKeys other = JwtTestKeys.rsaKeys();
            JwtServiceImpl service = activate("RS256", RSA.privateKeyPem(), "", other.publicKeyPem(),
                    DEFAULT_ISSUER, EXPIRATION_MINUTES, DEFAULT_MANDATORY_CLAIMS);

            assertNull(service.verifyJwt(service.createJwt("rakesh", Map.of("role", "admin"))));
        }
    }

    @Nested
    @DisplayName("activation")
    class Activation {

        @Test
        @DisplayName("every configuration entry is read exactly once")
        void readsTheConfiguration() {
            activateRsa("RS256");

            verify(config).signature_algorithm();
            verify(config).private_key();
            verify(config).private_key_password();
            verify(config).public_key();
            verify(config).default_issuer();
            verify(config).expiration_time();
            verify(config).log_jwt_verification_exception_trace();
            verify(config).mandatory_claims();
        }

        @Test
        @DisplayName("an undecodable private key fails activation with JwtKeyInitializationException")
        void undecodablePrivateKey() {
            stubUpToTheSigningKey("-----BEGIN PRIVATE KEY-----\nbm90LWEta2V5\n-----END PRIVATE KEY-----");

            assertThrows(JwtKeyInitializationException.class, () -> new JwtServiceImpl(config));
        }

        @Test
        @DisplayName("a private key without a PEM header fails activation with IllegalArgumentException")
        void privateKeyWithoutPemHeader() {
            stubUpToTheSigningKey("MIIEowIBAAKCAQEA");

            assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl(config));
        }

        @Test
        @DisplayName("a password protected key without a pass phrase fails activation")
        void encryptedKeyWithoutPassPhrase() {
            stubUpToTheSigningKey(JwtTestKeys.encryptedPrivateKeyPem(RSA.privateKey(), "secret"));

            assertThrows(IllegalArgumentException.class, () -> new JwtServiceImpl(config));
        }

        @Test
        @DisplayName("an undecodable public key fails activation with JwtKeyInitializationException")
        void undecodablePublicKey() {
            stubUpToTheSigningKey(RSA.privateKeyPem());
            when(config.public_key()).thenReturn("-----BEGIN PUBLIC KEY-----\nbm90LWEta2V5\n-----END PUBLIC KEY-----");

            assertThrows(JwtKeyInitializationException.class, () -> new JwtServiceImpl(config));
        }

        @ParameterizedTest(name = "signature_algorithm={0} activates but is unusable")
        @ValueSource(strings = {"HS256", "HS512", "PS256", "ES256", "none", ""})
        @DisplayName("BUG: an unsupported algorithm is not rejected at activation")
        void unsupportedAlgorithmFailsLate(String algorithm) {
            JwtServiceImpl service = activate(algorithm, RSA.privateKeyPem(), "", RSA.publicKeyPem(),
                    DEFAULT_ISSUER, EXPIRATION_MINUTES, DEFAULT_MANDATORY_CLAIMS);

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.createJwt("rakesh", Map.of("role", "admin")));
            assertEquals("SignatureAlgorithm cannot be null.", thrown.getMessage());
        }

        @Test
        @DisplayName("two components activated with the same configuration interoperate")
        void twoInstancesShareTheKeyMaterial() {
            JwtServiceImpl first = activateRsa("RS256");
            JwtServiceImpl second = activateRsa("RS256");

            assertNotNull(second.verifyJwt(first.createJwt("rakesh", Map.of("role", "admin"))));
        }
    }
}
