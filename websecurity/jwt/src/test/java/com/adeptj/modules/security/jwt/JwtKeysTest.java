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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JwtKeys}, the PEM to {@link java.security.Key} bridge used when the OSGi
 * components activate.
 */
@DisplayName("JwtKeys")
class JwtKeysTest {

    private static final String PASSPHRASE = "adeptj-test-passphrase";

    private static final String INVALID_PRIVATE_KEY_MESSAGE =
            "Invalid PrivateKey, must start either with -----BEGIN PRIVATE KEY-----"
                    + " or -----BEGIN ENCRYPTED PRIVATE KEY-----";

    private static final JwtTestKeys.RsaKeys RSA = JwtTestKeys.rsaKeys();

    private static String encryptedPrivateKeyPem;

    @BeforeAll
    static void encryptTheSharedTestKey() {
        encryptedPrivateKeyPem = JwtTestKeys.encryptedPrivateKeyPem(RSA.privateKey(), PASSPHRASE);
    }

    private static RsaSigningKeyInfo keyInfo(String privateKeyPem) {
        return new RsaSigningKeyInfo(privateKeyPem);
    }

    private static String withBody(String header, String footer, String body) {
        return header + "\n" + body + "\n" + footer;
    }

    /**
     * Valid base64 that is definitely not a DER encoded key.
     */
    private static String notAKeyBody() {
        return Base64.getEncoder().encodeToString("this is not a DER encoded key".getBytes());
    }

    @Nested
    @DisplayName("#createSigningKey(RsaSigningKeyInfo)")
    class CreateSigningKey {

        @Test
        @DisplayName("a PEM encoded PKCS#8 private key becomes a usable RSA private key")
        void plainPkcs8() {
            RsaSigningKeyInfo info = keyInfo(RSA.privateKeyPem());

            PrivateKey signingKey = JwtKeys.createSigningKey(info);

            assertNotNull(signingKey);
            assertEquals("RSA", signingKey.getAlgorithm());
            assertArrayEquals(RSA.privateKey().getEncoded(), signingKey.getEncoded());
        }

        @Test
        @DisplayName("the signing key really signs something the configured public key accepts")
        void signsAVerifiableToken() {
            String jwt = Jwts.builder().subject("rakesh")
                    .signWith(JwtKeys.createSigningKey(keyInfo(RSA.privateKeyPem())), Jwts.SIG.RS256).compact();

            assertEquals("rakesh", Jwts.parser().verifyWith(RSA.publicKey()).build()
                    .parseSignedClaims(jwt).getPayload().getSubject());
        }

        @Test
        @DisplayName("CRLF line endings inside the PEM are tolerated")
        void toleratesCrLf() {
            String crlf = RSA.privateKeyPem().replace("\n", "\r\n");

            PrivateKey signingKey = JwtKeys.createSigningKey(keyInfo(crlf));

            assertArrayEquals(RSA.privateKey().getEncoded(), signingKey.getEncoded());
        }

        @Test
        @DisplayName("a password protected PKCS#8 key is decrypted with the configured pass phrase")
        void encryptedPkcs8() {
            RsaSigningKeyInfo info = keyInfo(encryptedPrivateKeyPem);
            info.setPrivateKeyPassword(PASSPHRASE);

            PrivateKey signingKey = JwtKeys.createSigningKey(info);

            assertArrayEquals(RSA.privateKey().getEncoded(), signingKey.getEncoded());
            String jwt = Jwts.builder().subject("rakesh").signWith(signingKey, Jwts.SIG.RS256).compact();
            assertEquals("rakesh", Jwts.parser().verifyWith(RSA.publicKey()).build()
                    .parseSignedClaims(jwt).getPayload().getSubject());
        }

        @Test
        @DisplayName("a wrong pass phrase for an encrypted key fails the activation contract")
        void wrongPassPhrase() {
            RsaSigningKeyInfo info = keyInfo(encryptedPrivateKeyPem);
            info.setPrivateKeyPassword("wrong-pass-phrase");

            JwtKeyInitializationException thrown =
                    assertThrows(JwtKeyInitializationException.class, () -> JwtKeys.createSigningKey(info));
            assertNotNull(thrown.getCause());
        }

        @ParameterizedTest(name = "blank pass phrase [{0}] for an encrypted key is rejected")
        @ValueSource(strings = {"", " ", "\t"})
        void blankPassPhrase(String passPhrase) {
            RsaSigningKeyInfo info = keyInfo(encryptedPrivateKeyPem);
            info.setPrivateKeyPassword(passPhrase);

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtKeys.createSigningKey(info));
            assertEquals("privateKeyPassword can't be blank!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a missing pass phrase for an encrypted key is rejected")
        void missingPassPhrase() {
            RsaSigningKeyInfo info = keyInfo(encryptedPrivateKeyPem);

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtKeys.createSigningKey(info));
            assertEquals("privateKeyPassword can't be blank!!", thrown.getMessage());
        }

        @Test
        @DisplayName("anything that is not a PEM private key is rejected with a clear message")
        void notAPrivateKey() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtKeys.createSigningKey(keyInfo("MIIEowIBAAKCAQEA-not-a-pem")));
            assertEquals(INVALID_PRIVATE_KEY_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("the public key PEM is not accepted as a signing key")
        void publicKeyPemIsNotASigningKey() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtKeys.createSigningKey(keyInfo(RSA.publicKeyPem())));
            assertEquals(INVALID_PRIVATE_KEY_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("leading whitespace breaks the header check, so configs must be trimmed")
        void leadingWhitespaceIsRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtKeys.createSigningKey(keyInfo("\n" + RSA.privateKeyPem())));
            assertEquals(INVALID_PRIVATE_KEY_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("a well formed PEM whose body is not a key reports JwtKeyInitializationException")
        void undecodableKey() {
            String pem = withBody("-----BEGIN PRIVATE KEY-----", "-----END PRIVATE KEY-----", notAKeyBody());

            JwtKeyInitializationException thrown = assertThrows(JwtKeyInitializationException.class,
                    () -> JwtKeys.createSigningKey(keyInfo(pem)));
            assertInstanceOf(InvalidKeySpecException.class, thrown.getCause(), String.valueOf(thrown.getCause()));
        }

        @Test
        @DisplayName("BUG: a non base64 PEM body escapes as IllegalArgumentException instead of the "
                + "documented initialization exception")
        void nonBase64BodyIsNotWrapped() {
            String pem = withBody("-----BEGIN PRIVATE KEY-----", "-----END PRIVATE KEY-----", "not base64!!!");

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtKeys.createSigningKey(keyInfo(pem)));
            assertTrue(thrown.getMessage().contains("Illegal base64"), thrown.getMessage());
        }

        @Test
        @DisplayName("BUG: a missing footer is silently ignored")
        void missingFooterIsIgnored() {
            String withoutFooter = RSA.privateKeyPem()
                    .substring(0, RSA.privateKeyPem().indexOf("-----END PRIVATE KEY-----"));

            PrivateKey signingKey = JwtKeys.createSigningKey(keyInfo(withoutFooter));

            assertArrayEquals(RSA.privateKey().getEncoded(), signingKey.getEncoded());
        }
    }

    @Nested
    @DisplayName("#createVerificationKey(String)")
    class CreateVerificationKey {

        @Test
        @DisplayName("a PEM encoded X.509 public key becomes a usable RSA public key")
        void x509Pem() {
            PublicKey verificationKey = JwtKeys.createVerificationKey(RSA.publicKeyPem());

            assertNotNull(verificationKey);
            assertEquals("RSA", verificationKey.getAlgorithm());
            assertArrayEquals(RSA.publicKey().getEncoded(), verificationKey.getEncoded());
        }

        @Test
        @DisplayName("the verification key accepts tokens signed by the matching private key")
        void verifiesAToken() {
            String jwt = Jwts.builder().subject("rakesh").signWith(RSA.privateKey(), Jwts.SIG.RS256).compact();

            JwtVerifier verifier = new JwtVerifier(JwtKeys.createVerificationKey(RSA.publicKeyPem()), false);

            assertEquals("rakesh", verifier.verify(jwt).getSubject());
        }

        @Test
        @DisplayName("blank lines inside the PEM body are stripped")
        void toleratesBlankLines() {
            PublicKey verificationKey = JwtKeys.createVerificationKey(JwtTestKeys.withBlankLines(RSA.publicKeyPem()));

            assertArrayEquals(RSA.publicKey().getEncoded(), verificationKey.getEncoded());
        }

        @Test
        @DisplayName("anything that does not start with the PUBLIC KEY header is rejected")
        void notAPublicKey() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtKeys.createVerificationKey("not a public key"));
            assertEquals("Invalid PublicKey, must start with -----BEGIN PUBLIC KEY-----", thrown.getMessage());
        }

        @Test
        @DisplayName("the private key PEM is not accepted as a verification key")
        void privateKeyPemIsNotAVerificationKey() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtKeys.createVerificationKey(RSA.privateKeyPem()));
            assertEquals("Invalid PublicKey, must start with -----BEGIN PUBLIC KEY-----", thrown.getMessage());
        }

        @Test
        @DisplayName("a well formed PEM whose body is not a key reports JwtKeyInitializationException")
        void undecodableKey() {
            String pem = withBody("-----BEGIN PUBLIC KEY-----", "-----END PUBLIC KEY-----", notAKeyBody());

            JwtKeyInitializationException thrown = assertThrows(JwtKeyInitializationException.class,
                    () -> JwtKeys.createVerificationKey(pem));
            assertInstanceOf(InvalidKeySpecException.class, thrown.getCause(), String.valueOf(thrown.getCause()));
        }

        @Test
        @DisplayName("BUG: a non base64 PEM body escapes as IllegalArgumentException")
        void nonBase64BodyIsNotWrapped() {
            String pem = withBody("-----BEGIN PUBLIC KEY-----", "-----END PUBLIC KEY-----", "%%%not-base64%%%");

            assertThrows(IllegalArgumentException.class, () -> JwtKeys.createVerificationKey(pem));
        }
    }

    @Nested
    @DisplayName("RsaSigningKeyInfo")
    class SigningKeyInfo {

        @Test
        @DisplayName("the private key is fixed at construction, the pass phrase is mutable")
        void accessors() {
            RsaSigningKeyInfo info = new RsaSigningKeyInfo(RSA.privateKeyPem());

            assertSame(RSA.privateKeyPem(), info.getPrivateKey());
            assertNull(info.getPrivateKeyPassword());

            info.setPrivateKeyPassword(PASSPHRASE);
            assertEquals(PASSPHRASE, info.getPrivateKeyPassword());
        }

        @Test
        @DisplayName("the private key may be null, nothing validates it at construction time")
        @SuppressWarnings("DataFlowIssue")
        void doesNotValidate() {
            RsaSigningKeyInfo info = new RsaSigningKeyInfo(null);

            assertNull(info.getPrivateKey());
            assertThrows(IllegalArgumentException.class, () -> JwtKeys.createSigningKey(info));
        }
    }

    @Nested
    @DisplayName("JwtKeyInitializationException")
    class InitializationException {

        @Test
        @DisplayName("it is an unchecked exception carrying message and cause")
        void carriesMessageAndCause() {
            Exception cause = new IllegalStateException("boom");

            JwtKeyInitializationException thrown = new JwtKeyInitializationException("failed", cause);

            assertEquals("failed", thrown.getMessage());
            assertSame(cause, thrown.getCause());
            assertInstanceOf(RuntimeException.class, thrown);
        }

        @Test
        @DisplayName("it extends RuntimeException directly and cannot be subclassed")
        void isUncheckedAndFinal() {
            assertSame(RuntimeException.class, JwtKeyInitializationException.class.getSuperclass());
            assertTrue(java.lang.reflect.Modifier.isFinal(JwtKeyInitializationException.class.getModifiers()));
        }
    }
}
