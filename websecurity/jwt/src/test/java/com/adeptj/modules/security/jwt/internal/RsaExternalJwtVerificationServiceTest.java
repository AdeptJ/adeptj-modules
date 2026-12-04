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
import com.adeptj.modules.security.jwt.JwtKeyInitializationException;
import com.adeptj.modules.security.jwt.JwtTestKeys;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureAlgorithm;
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
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link RsaExternalJwtVerificationService}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RsaExternalJwtVerificationService")
class RsaExternalJwtVerificationServiceTest {

    private static final Instant REFERENCE = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    private static final JwtTestKeys.RsaKeys RSA = JwtTestKeys.rsaKeys();

    @Mock
    private RsaExternalJwtVerificationService.RsaExternalJwtConfig config;

    /**
     * The component reads exactly these two entries; {@code signature_algorithm} is declared in the
     * metatype but never looked at, which {@link #ignoresTheConfiguredAlgorithm()} asserts.
     */
    private RsaExternalJwtVerificationService activate(String publicKeyPem) {
        when(config.public_key()).thenReturn(publicKeyPem);
        when(config.log_jwt_verification_exception_trace()).thenReturn(false);
        return new RsaExternalJwtVerificationService(config);
    }

    private static String signedWithRsa(String subject) {
        return Jwts.builder()
                .subject(subject)
                .issuer("external-idp")
                .audience().add("adeptj").and()
                .id("jti-7")
                .issuedAt(Date.from(REFERENCE))
                .expiration(Date.from(REFERENCE.plusSeconds(600)))
                .claim("scope", "read")
                .signWith(RSA.privateKey(), Jwts.SIG.RS256)
                .compact();
    }

    @Nested
    @DisplayName("accepting tokens")
    class Accepting {

        @Test
        @DisplayName("a token signed by the configured key carries every claim through")
        void verifiesAndPropagatesClaims() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());

            JwtClaims claims = service.verifyJwt(signedWithRsa("rakesh"));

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
        @DisplayName("the PEM is re-read through JwtKeys, so the surrounding text does not matter")
        void acceptsAwkwardPemSpacing() {
            RsaExternalJwtVerificationService service =
                    activate(JwtTestKeys.withBlankLines(RSA.publicKeyPem()));

            assertEquals("rakesh", service.verifyJwt(signedWithRsa("rakesh")).getSubject());
        }

        @Test
        @DisplayName("a kid header the operator knows nothing about is simply ignored")
        void kidIsNotCheckedAtAll() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());

            String withUnknownKid = Jwts.builder().header().keyId("rotated-out-of-band-key").and()
                    .subject("rakesh").signWith(RSA.privateKey(), Jwts.SIG.RS256).compact();
            String withoutKid = Jwts.builder().subject("rakesh")
                    .signWith(RSA.privateKey(), Jwts.SIG.RS256).compact();

            // there is no KeyLocator or SigningKeyResolver in this component, so a bad kid can never
            // cause a rejection: both tokens verify because only the signature matters
            assertNotNull(service.verifyJwt(withUnknownKid));
            assertNotNull(service.verifyJwt(withoutKid));
        }
    }

    @Nested
    @DisplayName("rejecting tokens")
    class Rejecting {

        @Test
        @DisplayName("a token from another RSA key pair is rejected")
        void foreignKeyPair() throws Exception {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair foreign = generator.generateKeyPair();
            String jwt = Jwts.builder().subject("attacker").signWith(foreign.getPrivate(), Jwts.SIG.RS256).compact();

            assertNull(service.verifyJwt(jwt));
        }

        @Test
        @DisplayName("a re-signed payload is rejected")
        void tamperedPayload() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());
            String[] parts = signedWithRsa("rakesh").split("\\.");
            String forged = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("{\"sub\":\"attacker\"}".getBytes(StandardCharsets.UTF_8));

            assertNull(service.verifyJwt(parts[0] + "." + forged + "." + parts[2]));
        }

        @Test
        @DisplayName("a token that is not valid yet is rejected")
        void prematureToken() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());
            String jwt = Jwts.builder().subject("rakesh")
                    .notBefore(Date.from(REFERENCE.plusSeconds(3600)))
                    .expiration(Date.from(REFERENCE.plusSeconds(7200)))
                    .signWith(RSA.privateKey(), Jwts.SIG.RS256).compact();

            assertNull(service.verifyJwt(jwt));
        }

        @Test
        @DisplayName("an expired token is returned flagged as expired")
        void expiredToken() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());
            String jwt = Jwts.builder().subject("rakesh")
                    .expiration(Date.from(REFERENCE.minusSeconds(600)))
                    .signWith(RSA.privateKey(), Jwts.SIG.RS256).compact();

            JwtClaims claims = service.verifyJwt(jwt);

            assertNotNull(claims);
            assertTrue(claims.isExpired());
        }

        @Test
        @DisplayName("the classic alg none downgrade is rejected")
        void unsignedToken() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());

            assertNull(service.verifyJwt(Jwts.builder().subject("attacker").compact()));
        }

        @Test
        @DisplayName("HS256 forged with the public key bytes is rejected")
        void hmacForgedFromThePublicKey() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());
            SecretKey forged = Keys.hmacShaKeyFor(RSA.publicKey().getEncoded());

            String jwt = Jwts.builder().subject("attacker").signWith(forged, Jwts.SIG.HS256).compact();

            assertNull(service.verifyJwt(jwt));
        }

        @Test
        @DisplayName("an EC signed token is rejected by an RSA verifier")
        void ellipticCurveToken() throws Exception {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(256);
            KeyPair ec = generator.generateKeyPair();
            String jwt = Jwts.builder().subject("attacker").signWith(ec.getPrivate(), Jwts.SIG.ES256).compact();

            assertNull(service.verifyJwt(jwt));
        }

        @ParameterizedTest(name = "malformed input [{0}] is rejected")
        @ValueSource(strings = {"", " ", "not-a-jwt", "a.b", "a.b.c.d", "###"})
        void malformedToken(String jwt) {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());

            assertNull(service.verifyJwt(jwt));
        }

        @Test
        @DisplayName("a null token is rejected")
        void nullToken() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());

            assertNull(service.verifyJwt(null));
        }

        @Test
        @DisplayName("the issuer of an external token is not checked")
        void issuerIsNotChecked() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());
            String jwt = Jwts.builder().subject("rakesh").issuer("someone-else")
                    .signWith(RSA.privateKey(), Jwts.SIG.RS256).compact();

            JwtClaims claims = service.verifyJwt(jwt);

            assertNotNull(claims);
            assertEquals("someone-else", claims.getIssuer());
        }
    }

    @Nested
    @DisplayName("algorithm whitelist")
    class AlgorithmWhitelist {

        @Test
        @DisplayName("BUG: signature_algorithm is never read by the component")
        void ignoresTheConfiguredAlgorithm() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());

            verify(config).public_key();
            verify(config).log_jwt_verification_exception_trace();
            verify(config, never()).signature_algorithm();
        }

        @Test
        @DisplayName("BUG: any RSA-family algorithm the key allows is accepted, not only RS256")
        void acceptsEveryRsaFamilyAlgorithm() {
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());

            for (SignatureAlgorithm algorithm : new SignatureAlgorithm[]{
                    Jwts.SIG.RS256, Jwts.SIG.RS384, Jwts.SIG.RS512, Jwts.SIG.PS256, Jwts.SIG.PS384, Jwts.SIG.PS512}) {
                String jwt = Jwts.builder().subject("rakesh").signWith(RSA.privateKey(), algorithm).compact();

                JwtClaims claims = service.verifyJwt(jwt);

                // even though the metatype advertises RS256/RS384/RS512 only, PSS tokens pass too
                assertNotNull(claims, algorithm.getId() + " is accepted although it is not whitelisted");
                assertEquals("rakesh", claims.getSubject());
            }
        }

        @Test
        @DisplayName("an HMAC token signed with a 512 bit key is still rejected by the RSA component")
        void rejectsAnHmacToken() {
            SecretKey key = Keys.hmacShaKeyFor(JwtTestKeys.hmacSecret(64).getBytes(StandardCharsets.UTF_8));
            RsaExternalJwtVerificationService service = activate(RSA.publicKeyPem());

            String hs512 = Jwts.builder().subject("rakesh").signWith(key, Jwts.SIG.HS512).compact();

            assertNull(service.verifyJwt(hs512));
        }
    }

    @Nested
    @DisplayName("activation")
    class Activation {

        @Test
        @DisplayName("an undecodable public key fails activation with JwtKeyInitializationException")
        void undecodablePublicKey() {
            when(config.public_key()).thenReturn("-----BEGIN PUBLIC KEY-----\nbm90LWEta2V5\n-----END PUBLIC KEY-----");

            JwtKeyInitializationException thrown = assertThrows(JwtKeyInitializationException.class,
                    () -> new RsaExternalJwtVerificationService(config));
            assertNotNull(thrown.getCause());
        }

        @Test
        @DisplayName("a public key without the PEM header fails activation with IllegalArgumentException")
        void missingPemHeader() {
            when(config.public_key()).thenReturn("MIGfMA0GCSqGSIb3DQEBAQUAA4GN");

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new RsaExternalJwtVerificationService(config));
            assertEquals("Invalid PublicKey, must start with -----BEGIN PUBLIC KEY-----", thrown.getMessage());
        }

        @Test
        @DisplayName("a non base64 body is reported as IllegalArgumentException, not the init exception")
        void nonBase64Body() {
            when(config.public_key()).thenReturn("-----BEGIN PUBLIC KEY-----\n!!! not base64 !!!\n-----END PUBLIC KEY-----");

            assertThrows(IllegalArgumentException.class, () -> new RsaExternalJwtVerificationService(config));
        }

        @Test
        @DisplayName("a signature exception never happens during activation, only the key is parsed")
        void activationDoesNoCrypto() {
            when(config.public_key()).thenReturn(RSA.publicKeyPem());
            when(config.log_jwt_verification_exception_trace()).thenReturn(true);

            RsaExternalJwtVerificationService service = new RsaExternalJwtVerificationService(config);

            assertNotNull(service);
            assertNull(service.verifyJwt("not-a-jwt"));
        }

        @Test
        @DisplayName("the component implements the service interface OSGi registers")
        void implementsTheServiceInterface() {
            when(config.public_key()).thenReturn(RSA.publicKeyPem());
            when(config.log_jwt_verification_exception_trace()).thenReturn(false);

            RsaExternalJwtVerificationService service = new RsaExternalJwtVerificationService(config);

            assertInstanceOf(ExternalJwtVerificationService.class, service);
            // verifyJwt never propagates a SignatureException: an unverifiable token is a null result
            assertNull(service.verifyJwt("not-a-jwt"));
        }
    }
}
