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

import io.jsonwebtoken.security.Keys;

import javax.crypto.Cipher;
import javax.crypto.EncryptedPrivateKeyInfo;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.PBEParameterSpec;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Test only key material.
 *
 * <p>Every key is generated with the JCA at runtime, so the suite is self contained: no keystore,
 * no certificate file and no network access. The RSA keys are re-encoded through
 * {@link KeyFactory} exactly the way {@link JwtKeys} does, which also proves that the PEM fixtures
 * handed to the production code are real PKCS#8 / X.509 structures.</p>
 */
public final class JwtTestKeys {

    /**
     * Classic PBES1 scheme that every JDK ships with, so the encrypted key test never depends on
     * optional providers.
     */
    private static final String PBE_ALGORITHM = "PBEWithMD5AndDES";

    /**
     * PBEWithMD5AndDES mandates an 8 byte salt.
     */
    private static final byte[] PBE_SALT = "AdeptJ01".getBytes(StandardCharsets.UTF_8);

    private static final int PBE_ITERATION_COUNT = 1000;

    private static final Base64.Encoder MIME = Base64.getMimeEncoder(64, new byte[]{'\n'});

    private JwtTestKeys() {
    }

    /**
     * A matching RSA key pair together with the PEM text the OSGi configuration would carry.
     */
    public record RsaKeys(PrivateKey privateKey, PublicKey publicKey,
                          String privateKeyPem, String publicKeyPem) {
    }

    /**
     * @return a fresh 2048 bit RSA key pair, PEM encoded the way {@code JwtConfig} expects it.
     */
    public static RsaKeys rsaKeys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            PrivateKey privateKey = keyFactory.generatePrivate(new PKCS8EncodedKeySpec(pair.getPrivate().getEncoded()));
            PublicKey publicKey = keyFactory.generatePublic(new X509EncodedKeySpec(pair.getPublic().getEncoded()));
            return new RsaKeys(privateKey, publicKey,
                    pem("-----BEGIN PRIVATE KEY-----", "-----END PRIVATE KEY-----", privateKey.getEncoded()),
                    pem("-----BEGIN PUBLIC KEY-----", "-----END PUBLIC KEY-----", publicKey.getEncoded()));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to build RSA test keys", ex);
        }
    }

    /**
     * Re-wraps a PEM public key with arbitrary surrounding whitespace, which is how keys pasted
     * into a console configuration usually look.
     */
    public static String withBlankLines(String publicKeyPem) {
        int bodyStart = publicKeyPem.indexOf('\n') + 1;
        int bodyEnd = publicKeyPem.lastIndexOf('\n');
        return publicKeyPem.substring(0, bodyStart) + "\n"
                + publicKeyPem.substring(bodyStart, bodyEnd) + "\n\n"
                + publicKeyPem.substring(bodyEnd);
    }

    /**
     * @return a PEM {@code ENCRYPTED PRIVATE KEY} (PKCS#8 encrypted with a PBE passphrase) for the
     *         given private key.
     */
    public static String encryptedPrivateKeyPem(PrivateKey privateKey, String passphrase) {
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance(PBE_ALGORITHM);
            SecretKey pbeKey = factory.generateSecret(new PBEKeySpec(passphrase.toCharArray()));
            AlgorithmParameters parameters = AlgorithmParameters.getInstance(PBE_ALGORITHM);
            parameters.init(new PBEParameterSpec(PBE_SALT, PBE_ITERATION_COUNT));
            Cipher cipher = Cipher.getInstance(PBE_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, pbeKey, parameters);
            byte[] encrypted = new EncryptedPrivateKeyInfo(parameters, cipher.doFinal(privateKey.getEncoded())).getEncoded();
            return pem("-----BEGIN ENCRYPTED PRIVATE KEY-----", "-----END ENCRYPTED PRIVATE KEY-----", encrypted);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to encrypt the RSA test key", ex);
        }
    }

    /**
     * A real HMAC key produced by {@link KeyGenerator} and wrapped by jjwt, so the key length
     * matches the algorithm the tests sign with.
     *
     * @param keyBits 256, 384 or 512
     */
    public static SecretKey hmacKey(int keyBits) {
        try {
            KeyGenerator generator = KeyGenerator.getInstance(switch (keyBits) {
                case 256 -> "HmacSHA256";
                case 384 -> "HmacSHA384";
                case 512 -> "HmacSHA512";
                default -> throw new IllegalArgumentException("Unsupported HMAC key size: " + keyBits);
            });
            generator.init(keyBits);
            return Keys.hmacShaKeyFor(generator.generateKey().getEncoded());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Unable to build HMAC test key", ex);
        }
    }

    /**
     * @return a pure ASCII secret of exactly {@code chars} bytes, because the production code reads
     *         the configured HMAC key as a {@code String} and takes its UTF-8 bytes.
     */
    public static String hmacSecret(int chars) {
        StringBuilder secret = new StringBuilder(chars);
        for (int i = 0; i < chars; i++) {
            secret.append((char) ('a' + (i % 26)));
        }
        return secret.toString();
    }

    /**
     * Same key derivation the production code performs: configured text to UTF-8 bytes to HMAC key.
     */
    public static SecretKey hmacKeyFromSecret(String secret) {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private static String pem(String header, String footer, byte[] der) {
        return header + "\n" + MIME.encodeToString(der) + "\n" + footer;
    }
}
