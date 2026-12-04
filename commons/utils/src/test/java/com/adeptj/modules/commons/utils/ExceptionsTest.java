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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link Exceptions}.
 */
@DisplayName("Exceptions")
class ExceptionsTest {

    private static final IOException CAUSE = new IOException("boom");

    @Nested
    @DisplayName("#runtime(Exception)")
    class Runtime {

        @Test
        void wrapsGivenExceptionInRuntimeException() {
            RuntimeException wrapped = Exceptions.runtime(CAUSE);
            assertInstanceOf(RuntimeException.class, wrapped);
            assertSame(CAUSE, wrapped.getCause());
        }

        @Test
        @DisplayName("the wrapping exception adopts the cause's toString as its message")
        void messageComesFromTheCause() {
            assertEquals(CAUSE.toString(), Exceptions.runtime(CAUSE).getMessage());
        }
    }

    @Nested
    @DisplayName("#state(Exception)")
    class StateWithException {

        @Test
        void wrapsGivenExceptionInIllegalStateException() {
            IllegalStateException wrapped = Exceptions.state(CAUSE);
            assertSame(CAUSE, wrapped.getCause());
        }
    }

    @Nested
    @DisplayName("#state(Supplier)")
    class StateWithSupplier {

        @Test
        void usesSuppliedMessage() {
            IllegalStateException ex = Exceptions.state(() -> "bad state");
            assertEquals("bad state", ex.getMessage());
            assertNull(ex.getCause());
        }

        @Test
        void supplierIsActuallyInvoked() {
            AtomicInteger invocations = new AtomicInteger();
            Exceptions.state(() -> {
                invocations.incrementAndGet();
                return "msg";
            });
            assertEquals(1, invocations.get());
        }

        @Test
        void canBeThrownDirectly() {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> {
                        throw Exceptions.state(() -> "throw me");
                    });
            assertEquals("throw me", thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("#arg(Exception)")
    class ArgWithException {

        @Test
        void wrapsGivenExceptionInIllegalArgumentException() {
            IllegalArgumentException wrapped = Exceptions.arg(CAUSE);
            assertSame(CAUSE, wrapped.getCause());
        }
    }

    @Nested
    @DisplayName("#arg(Supplier)")
    class ArgWithSupplier {

        @Test
        void usesSuppliedMessage() {
            Supplier<String> supplier = () -> "bad arg";
            IllegalArgumentException ex = Exceptions.arg(supplier);
            assertEquals("bad arg", ex.getMessage());
            assertNull(ex.getCause());
        }
    }
}
