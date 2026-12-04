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

package com.adeptj.modules.commons.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link JacksonException}.
 */
@DisplayName("JacksonException")
class JacksonExceptionTest {

    @Test
    @DisplayName("is unchecked because JSON (de)serialization is not a declared failure")
    void isUnchecked() {
        assertInstanceOf(RuntimeException.class, new JacksonException(new IOException("bad json")));
    }

    @Test
    void keepsTheOriginalCause() {
        IOException cause = new IOException("bad json");
        assertSame(cause, new JacksonException(cause).getCause());
    }

    @Test
    @DisplayName("the message is derived from the cause, exposing the JDK exception type")
    void messageComesFromTheCause() {
        IOException cause = new IOException("bad json");
        assertEquals(cause.toString(), new JacksonException(cause).getMessage());
    }

    @Test
    void nullCauseIsTolerated() {
        assertNull(new JacksonException(null).getCause());
    }

    @Test
    @DisplayName("survives Java serialization with its cause intact")
    void survivesSerializationRoundTrip() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(new JacksonException(new IOException("bad json")));
        }
        Object restored;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = in.readObject();
        }

        assertInstanceOf(JacksonException.class, restored);
        assertEquals("java.io.IOException: bad json", ((JacksonException) restored).getMessage());
    }

    @Test
    @DisplayName("SUSPECTED BUG: no (String) constructor, so a message can only be smuggled in via the cause")
    void hasOnlyTheCauseConstructor() {
        assertEquals(1, JacksonException.class.getConstructors().length);
        assertThrows(NoSuchMethodException.class, () -> JacksonException.class.getConstructor(String.class));
        assertThrows(NoSuchMethodException.class,
                () -> JacksonException.class.getConstructor(String.class, Throwable.class));
    }
}
