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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link RsaSigningKeyInfo}, the holder for the RSA private key and its password.
 */
@DisplayName("RsaSigningKeyInfo")
class RsaSigningKeyInfoTest {

    private static final String PEM = "-----BEGIN RSA PRIVATE KEY-----\nMIIEowIBAA\n-----END RSA PRIVATE KEY-----";

    @Test
    @DisplayName("the private key given at construction is what comes back out")
    void privateKeyIsPreserved() {
        RsaSigningKeyInfo info = new RsaSigningKeyInfo(PEM);

        assertSame(PEM, info.getPrivateKey());
    }

    @Test
    @DisplayName("the password is unset until somebody sets it")
    void passwordStartsNull() {
        assertNull(new RsaSigningKeyInfo(PEM).getPrivateKeyPassword());
    }

    @Test
    @DisplayName("the password is mutable, because JwtKeys sets it after decrypting the PEM header")
    void passwordCanBeSet() {
        RsaSigningKeyInfo info = new RsaSigningKeyInfo(PEM);

        info.setPrivateKeyPassword("secret");

        assertEquals("secret", info.getPrivateKeyPassword());
    }

    @Test
    @DisplayName("an unencrypted PEM is represented by a null password, not an empty string")
    void unencryptedPemUsesNullPassword() {
        RsaSigningKeyInfo info = new RsaSigningKeyInfo(PEM);
        info.setPrivateKeyPassword(null);

        assertNull(info.getPrivateKeyPassword());
    }

    @Test
    @DisplayName("the private key is final, so only the password can be filled in later")
    void privateKeyFieldIsFinal() throws Exception {
        var privateKey = RsaSigningKeyInfo.class.getDeclaredField("privateKey");
        var password = RsaSigningKeyInfo.class.getDeclaredField("privateKeyPassword");

        assertTrue(java.lang.reflect.Modifier.isPrivate(privateKey.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isFinal(privateKey.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isPrivate(password.getModifiers()));
        assertSame(String.class, privateKey.getType());
        assertSame(String.class, password.getType());
        assertEquals(2, RsaSigningKeyInfo.class.getDeclaredFields().length);
    }

    @Test
    @DisplayName("no toString override, so a key holder in a log line prints no key material")
    void toStringDoesNotLeakKeyMaterial() {
        RsaSigningKeyInfo info = new RsaSigningKeyInfo(PEM);
        info.setPrivateKeyPassword("secret");

        String rendered = info.toString();

        assertTrue(rendered.startsWith("com.adeptj.modules.security.jwt.RsaSigningKeyInfo@"), rendered);
        assertFalse(rendered.contains("secret"), "the password must not be printable");
        assertFalse(rendered.contains("MIIEowIBAA"), "the private key must not be printable");
    }

    @Test
    @DisplayName("identity equals, so two holders of the same PEM are not interchangeable map keys")
    void equalsIsIdentity() {
        assertNotEquals(new RsaSigningKeyInfo(PEM), new RsaSigningKeyInfo(PEM));
    }
}
