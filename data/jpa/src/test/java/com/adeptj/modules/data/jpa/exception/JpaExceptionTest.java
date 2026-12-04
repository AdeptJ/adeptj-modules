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

package com.adeptj.modules.data.jpa.exception;

import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link JpaException}.
 */
@DisplayName("JpaException")
class JpaExceptionTest {

    @Test
    @DisplayName("is unchecked so a repository method need not declare it")
    void isUnchecked() {
        assertInstanceOf(RuntimeException.class, new JpaException(new PersistenceException("boom")));
    }

    @Test
    void keepsTheOriginalCause() {
        PersistenceException cause = new PersistenceException("boom");
        assertSame(cause, new JpaException(cause).getCause());
    }

    @Test
    @DisplayName("the message is the cause's toString, so the provider class name leaks into it")
    void messageComesFromTheCause() {
        PersistenceException cause = new PersistenceException("boom");
        assertEquals(cause.toString(), new JpaException(cause).getMessage());
    }

    @Test
    void nullCauseIsTolerated() {
        assertNull(new JpaException(null).getCause());
        assertNull(new JpaException(null).getMessage());
    }

    @Test
    @DisplayName("there is no way to supply a message of one's own")
    void hasOnlyTheCauseConstructor() {
        assertEquals(1, JpaException.class.getConstructors().length);
        assertThrows(NoSuchMethodException.class, () -> JpaException.class.getConstructor(String.class));
        assertThrows(NoSuchMethodException.class,
                () -> JpaException.class.getConstructor(String.class, Throwable.class));
    }

    @Test
    @DisplayName("survives Java serialization with its cause intact")
    void survivesSerializationRoundTrip() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(new JpaException(new PersistenceException("boom")));
        }
        Object restored;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = in.readObject();
        }

        assertInstanceOf(JpaException.class, restored);
        assertEquals("jakarta.persistence.PersistenceException: boom",
                ((JpaException) restored).getMessage());
    }
}
