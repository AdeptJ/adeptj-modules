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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.security.GeneralSecurityException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JwtKeyInitializationException}.
 */
@DisplayName("JwtKeyInitializationException")
class JwtKeyInitializationExceptionTest {

    @Test
    @DisplayName("is unchecked so bundle activation, not the caller, reports a bad key")
    void isUnchecked() {
        assertInstanceOf(RuntimeException.class,
                new JwtKeyInitializationException("bad key", new GeneralSecurityException("no provider")));
    }

    @Test
    @DisplayName("keeps both the message and the cause")
    void keepsMessageAndCause() {
        GeneralSecurityException cause = new GeneralSecurityException("no provider");
        JwtKeyInitializationException thrown =
                new JwtKeyInitializationException("Problem while initializing Private Key", cause);

        assertEquals("Problem while initializing Private Key", thrown.getMessage());
        assertSame(cause, thrown.getCause());
    }

    @Test
    @DisplayName("cannot be created without a cause: the only constructor needs one")
    void requiresACause() {
        assertEquals(1, JwtKeyInitializationException.class.getConstructors().length);
        assertThrows(NoSuchMethodException.class,
                () -> JwtKeyInitializationException.class.getConstructor(String.class));
        assertThrows(NoSuchMethodException.class,
                () -> JwtKeyInitializationException.class.getConstructor(Throwable.class));
    }

    @Test
    @DisplayName("is final, so no subclass can weaken it")
    void isFinal() {
        assertTrue(java.lang.reflect.Modifier.isFinal(JwtKeyInitializationException.class.getModifiers()));
    }

    @Test
    @DisplayName("survives Java serialization with message and cause intact")
    void survivesSerializationRoundTrip() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(new JwtKeyInitializationException("bad key", new GeneralSecurityException("x")));
        }
        Object restored;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = in.readObject();
        }

        assertInstanceOf(JwtKeyInitializationException.class, restored);
        JwtKeyInitializationException unwrapped = (JwtKeyInitializationException) restored;
        assertEquals("bad key", unwrapped.getMessage());
        assertInstanceOf(GeneralSecurityException.class, unwrapped.getCause());
    }

    @Test
    @DisplayName("a null cause is accepted, leaving only the message")
    void nullCauseIsAccepted() {
        JwtKeyInitializationException thrown = new JwtKeyInitializationException("no cause", null);

        assertNull(thrown.getCause());
        assertEquals("no cause", thrown.getMessage());
    }
}
