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

package com.adeptj.modules.jaxrs.resteasy.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ObjectInputStream;
import java.io.ObjectStreamClass;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ResteasyBootstrapException}.
 */
@DisplayName("ResteasyBootstrapException")
class ResteasyBootstrapExceptionTest {

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        @DisplayName("the message and the cause are kept as given")
        void keepsMessageAndCause() {
            IllegalStateException cause = new IllegalStateException("bootstrap failed");
            ResteasyBootstrapException exception = new ResteasyBootstrapException("JAX-RS bootstrap failed", cause);
            assertEquals("JAX-RS bootstrap failed", exception.getMessage());
            assertSame(cause, exception.getCause());
        }

        @Test
        @DisplayName("a null message is allowed and is never replaced")
        void nullMessageIsAllowed() {
            RuntimeException cause = new RuntimeException();
            ResteasyBootstrapException exception = new ResteasyBootstrapException(null, cause);
            assertNull(exception.getMessage());
            assertSame(cause, exception.getCause());
        }

        @Test
        @DisplayName("a null cause is allowed")
        void nullCauseIsAllowed() {
            ResteasyBootstrapException exception = new ResteasyBootstrapException("no cause", null);
            assertEquals("no cause", exception.getMessage());
            assertNull(exception.getCause());
        }

        @Test
        @DisplayName("it is unchecked so it can leave the Servlet lifecycle")
        void isRuntimeException() {
            assertInstanceOf(RuntimeException.class, new ResteasyBootstrapException("x", null));
        }

        @Test
        @DisplayName("the stack trace is the one of the bootstrap failure itself")
        void hasItsOwnStackTrace() {
            ResteasyBootstrapException exception = new ResteasyBootstrapException("x", new Error("root"));
            assertTrue(exception.getStackTrace().length > 0);
            assertEquals(0, exception.getSuppressed().length);
        }
    }

    @Nested
    @DisplayName("serialization contract")
    class Serialization {

        @Test
        void declaresTheSerialVersionUid() {
            assertEquals(3361307228148474881L,
                    ObjectStreamClass.lookup(ResteasyBootstrapException.class).getSerialVersionUID());
        }

        @Test
        @DisplayName("an instance survives serialization, the servlet container may serialize it")
        void isSerializable() throws Exception {
            ResteasyBootstrapException written = new ResteasyBootstrapException("serialized",
                    new IllegalStateException("cause"));
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try (java.io.ObjectOutputStream out = new java.io.ObjectOutputStream(bytes)) {
                out.writeObject(written);
            }
            ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()));
            ResteasyBootstrapException read = (ResteasyBootstrapException) in.readObject();
            assertEquals("serialized", read.getMessage());
            assertInstanceOf(IllegalStateException.class, read.getCause());
            assertEquals("cause", read.getCause().getMessage());
        }

        @Test
        @DisplayName("throwing it does not wrap it again")
        void rethrowKeepsIdentity() {
            ResteasyBootstrapException exception = new ResteasyBootstrapException("x", null);
            ResteasyBootstrapException thrown = assertThrows(ResteasyBootstrapException.class, () -> {
                throw exception;
            });
            assertSame(exception, thrown);
        }
    }
}
