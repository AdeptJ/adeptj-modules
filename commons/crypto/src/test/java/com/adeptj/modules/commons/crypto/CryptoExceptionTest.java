/*
###############################################################################
#                                                                             #
#    Copyright 2016-2024, AdeptJ (http://www.adeptj.com)                      #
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

package com.adeptj.modules.commons.crypto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CryptoException}.
 *
 * @author Rakesh Kumar
 */
@DisplayName("CryptoException")
class CryptoExceptionTest {

    private static final IllegalStateException CAUSE = new IllegalStateException("tag mismatch");

    @Test
    @DisplayName("is an unchecked exception")
    void isRuntimeException() {
        assertInstanceOf(RuntimeException.class, new CryptoException(CAUSE));
        assertInstanceOf(Serializable.class, new CryptoException(CAUSE));
    }

    @Test
    @DisplayName("keeps the wrapped failure as its cause and its toString as its message")
    void wrapsCause() {
        CryptoException exception = new CryptoException(CAUSE);
        assertSame(CAUSE, exception.getCause());
        assertEquals("java.lang.IllegalStateException: tag mismatch", exception.getMessage());
        assertEquals(exception.getMessage(), exception.getLocalizedMessage());
    }

    @Test
    @DisplayName("has exactly one public constructor taking a Throwable")
    void hasSingleCauseConstructor() {
        Constructor<?>[] constructors = CryptoException.class.getConstructors();
        assertEquals(1, constructors.length);
        assertArrayEquals(new Class<?>[]{Throwable.class}, constructors[0].getParameterTypes());
    }

    @Nested
    @DisplayName("#CryptoException(Throwable)")
    class CauseConstructor {

        @Test
        @DisplayName("a null cause leaves both message and cause unset")
        void nullCause() {
            CryptoException exception = new CryptoException(null);
            assertNull(exception.getCause());
            assertNull(exception.getMessage());
        }

        @Test
        @DisplayName("carries the stack trace of the throw site")
        void capturesStackTrace() {
            CryptoException exception = assertThrows(CryptoException.class, () -> {
                throw new CryptoException(CAUSE);
            });
            assertTrue(exception.getStackTrace().length > 0);
            assertEquals(CryptoExceptionTest.CauseConstructor.class.getName(),
                    exception.getStackTrace()[0].getClassName());
        }

        @Test
        @DisplayName("nests arbitrarily deep without losing the root cause chain")
        void nestedCauses() {
            Exception root = new IllegalStateException("root");
            CryptoException exception = new CryptoException(new RuntimeException("middle", root));
            assertEquals("middle", exception.getCause().getMessage());
            assertSame(root, exception.getCause().getCause());
        }

        @Test
        @DisplayName("survives java serialization with message and cause intact")
        void serializable() throws Exception {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(new CryptoException(CAUSE));
            }
            CryptoException restored;
            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                restored = (CryptoException) in.readObject();
            }
            assertEquals("java.lang.IllegalStateException: tag mismatch", restored.getMessage());
            assertInstanceOf(IllegalStateException.class, restored.getCause());
            assertEquals("tag mismatch", restored.getCause().getMessage());
        }

        @Test
        @DisplayName("declares a stable serialVersionUID")
        void declaresSerialVersionUid() throws Exception {
            Field field = CryptoException.class.getDeclaredField("serialVersionUID");
            assertTrue(Modifier.isPrivate(field.getModifiers()));
            assertTrue(Modifier.isStatic(field.getModifiers()));
            assertTrue(Modifier.isFinal(field.getModifiers()));
            field.setAccessible(true);
            assertEquals(7698185120915491624L, field.getLong(null));
        }
    }
}
