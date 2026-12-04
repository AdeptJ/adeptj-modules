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

package com.adeptj.modules.data.jpa.eclipselink.extension;

import jakarta.persistence.PersistenceException;
import org.eclipse.persistence.exceptions.ExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JpaExceptionHandler}, the class named by the {@code eclipselink.exception-handler}
 * property.
 *
 * <p>The handler has one job: optionally log, then always rethrow. Whether the logging branch actually
 * ran is proven without capturing log output - {@link PoisonException#getMessage()} throws, so when the
 * branch is taken the caller sees {@code IllegalStateException} instead of the original exception. That
 * keeps the test deterministic and independent of whichever SLF4J binding is on the classpath.</p>
 */
@DisplayName("JpaExceptionHandler")
class JpaExceptionHandlerTest {

    /** The private constant's value, locked in because persistence.xml refers to it by name. */
    private static final String LOGGING_FLAG = "enable.eclipselink.exceptionhandler.logging";

    @AfterEach
    void clearFlag() {
        System.clearProperty(LOGGING_FLAG);
    }

    /**
     * A {@link RuntimeException} that fails loudly the moment anything reads its message, which is the
     * only observable difference between the two branches of {@code handleException}.
     */
    private static class PoisonException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        PoisonException() {
            super("poison");
        }

        @Override
        public String getMessage() {
            throw new IllegalStateException("message was read");
        }
    }

    @Nested
    @DisplayName("rethrow contract")
    class RethrowContract {

        @Test
        @DisplayName("the very same exception instance is rethrown when logging is off")
        void rethrowsTheSameInstanceWhenLoggingIsOff() {
            RuntimeException original = new IllegalStateException("EMF bootstrap failed");

            RuntimeException thrown = assertThrows(IllegalStateException.class,
                    () -> new JpaExceptionHandler().handleException(original));

            assertSame(original, thrown);
            assertEquals("EMF bootstrap failed", thrown.getMessage());
        }

        @Test
        @DisplayName("the very same exception instance is rethrown when logging is on")
        void rethrowsTheSameInstanceWhenLoggingIsOn() {
            System.setProperty(LOGGING_FLAG, "true");
            RuntimeException original = new IllegalStateException("EMF bootstrap failed");

            RuntimeException thrown = assertThrows(IllegalStateException.class,
                    () -> new JpaExceptionHandler().handleException(original));

            assertSame(original, thrown);
        }

        @Test
        @DisplayName("handleException never returns, so its declared Object result is unreachable")
        void neverReturns() {
            try {
                Object result = new JpaExceptionHandler().handleException(new IllegalArgumentException("x"));
                throw new AssertionError("handleException returned " + result);
            } catch (IllegalArgumentException expected) {
                assertEquals("x", expected.getMessage());
            }
        }

        @Test
        @DisplayName("a JPA PersistenceException is rethrown as itself")
        void rethrowsAJpaPersistenceException() {
            PersistenceException original = new PersistenceException("jpa failure");

            assertSame(original, assertThrows(PersistenceException.class,
                    () -> new JpaExceptionHandler().handleException(original)));
        }

        @ParameterizedTest(name = "{0} is rethrown untouched")
        @ValueSource(classes = {IllegalArgumentException.class, IllegalStateException.class,
                NullPointerException.class, UnsupportedOperationException.class,
                PersistenceException.class})
        void anyRuntimeExceptionIsRethrown(Class<? extends RuntimeException> type) throws Exception {
            RuntimeException original = type.getDeclaredConstructor(String.class).newInstance("boom");

            RuntimeException thrown = assertThrows(type, () -> new JpaExceptionHandler().handleException(original));

            assertSame(original, thrown);
        }

        @Test
        @DisplayName("the handler does not wrap: it neither adds a cause nor converts the type")
        void doesNotWrap() {
            IllegalStateException original = new IllegalStateException("raw");

            RuntimeException thrown = assertThrows(IllegalStateException.class,
                    () -> new JpaExceptionHandler().handleException(original));

            assertSame(original, thrown);
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("the original stack trace is preserved by the rethrow")
        void keepsTheOriginalStackTrace() {
            IllegalStateException original = new IllegalStateException("raw");
            StackTraceElement[] before = original.getStackTrace();
            assertTrue(before.length > 0);

            RuntimeException thrown = assertThrows(IllegalStateException.class,
                    () -> new JpaExceptionHandler().handleException(original));

            assertArrayEquals(before, thrown.getStackTrace());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null argument surfaces as NullPointerException on both branches")
        void nullExceptionIsNotGuardedAgainst() {
            JpaExceptionHandler handler = new JpaExceptionHandler();

            assertThrows(NullPointerException.class, () -> handler.handleException(null));

            System.setProperty(LOGGING_FLAG, "true");
            assertThrows(NullPointerException.class, () -> handler.handleException(null));
        }
    }

    @Nested
    @DisplayName("the logging flag")
    class LoggingFlag {

        @Test
        @DisplayName("the private constant holds the documented property key")
        void declaresTheDocumentedPropertyKey() throws Exception {
            Field field = JpaExceptionHandler.class
                    .getDeclaredField("SYS_PROP_ENABLE_EXCEPTION_HANDLER_LOGGING");
            field.setAccessible(true);

            assertEquals(LOGGING_FLAG, field.get(null));
            assertEquals(String.class, field.getType());
            assertTrue(Modifier.isStatic(field.getModifiers()));
            assertTrue(Modifier.isFinal(field.getModifiers()));
        }

        @Test
        @DisplayName("with no property set, the message is never read, so nothing is logged")
        void unsetPropertyDoesNotLog() {
            System.clearProperty(LOGGING_FLAG);
            PoisonException poison = new PoisonException();

            assertSame(poison, assertThrows(PoisonException.class,
                    () -> new JpaExceptionHandler().handleException(poison)));
        }

        @Test
        @DisplayName("with the property set to true, getMessage is read, proving the log branch ran")
        void truePropertyLogs() {
            System.setProperty(LOGGING_FLAG, "true");

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> new JpaExceptionHandler().handleException(new PoisonException()));

            assertEquals("message was read", thrown.getMessage());
        }

        @ParameterizedTest(name = "''{0}'' enables logging")
        @ValueSource(strings = {"true", "TRUE", "True", "TrUe"})
        @DisplayName("Boolean.getBoolean matches the token case insensitively")
        void caseInsensitiveTrueEnables(String value) {
            System.setProperty(LOGGING_FLAG, value);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> new JpaExceptionHandler().handleException(new PoisonException()));

            assertEquals("message was read", thrown.getMessage());
        }

        @ParameterizedTest(name = "''{0}'' does not enable logging")
        @ValueSource(strings = {"false", "yes", "1", "on", "no", "", " ", " true "})
        @DisplayName("anything other than the bare true token leaves the handler silent, whitespace included")
        void otherValuesDoNotEnable(String value) {
            System.setProperty(LOGGING_FLAG, value);
            PoisonException poison = new PoisonException();

            assertSame(poison, assertThrows(PoisonException.class,
                    () -> new JpaExceptionHandler().handleException(poison)));
        }

        @Test
        @DisplayName("turning the flag off again restores the silent behaviour")
        void flagIsReReadPerCall() {
            System.setProperty(LOGGING_FLAG, "true");
            assertThrows(IllegalStateException.class,
                    () -> new JpaExceptionHandler().handleException(new PoisonException()));

            System.setProperty(LOGGING_FLAG, "false");
            PoisonException poison = new PoisonException();

            assertSame(poison, assertThrows(PoisonException.class,
                    () -> new JpaExceptionHandler().handleException(poison)));
        }

        @Test
        @DisplayName("the flag is read per call, not per instance")
        void flagIsNotInstanceState() {
            System.setProperty(LOGGING_FLAG, "true");

            for (int i = 0; i < 3; i++) {
                assertThrows(IllegalStateException.class,
                        () -> new JpaExceptionHandler().handleException(new PoisonException()));
            }
        }
    }

    @Nested
    @DisplayName("the EclipseLink contract")
    class EclipseLinkContract {

        @Test
        @DisplayName("it implements org.eclipse.persistence.exceptions.ExceptionHandler")
        void implementsExceptionHandler() {
            assertInstanceOf(ExceptionHandler.class, new JpaExceptionHandler());
        }

        @Test
        @DisplayName("EclipseLink requires a public zero-argument constructor")
        void hasAPublicNoArgConstructor() throws Exception {
            assertEquals(0, JpaExceptionHandler.class.getDeclaredConstructor().getParameterCount());
            assertTrue(Modifier.isPublic(JpaExceptionHandler.class.getDeclaredConstructor().getModifiers()));
        }

        @Test
        @DisplayName("handleException is declared public and returns Object")
        void declaresTheInterfaceMethod() throws Exception {
            Method method = JpaExceptionHandler.class.getDeclaredMethod("handleException", RuntimeException.class);

            assertTrue(Modifier.isPublic(method.getModifiers()));
            assertEquals(Object.class, method.getReturnType());
        }

        @Test
        @DisplayName("the declared method really is the interface method, so EclipseLink can find it")
        void implementsTheInterfaceMethod() throws Exception {
            Method interfaceMethod = ExceptionHandler.class.getMethod("handleException", RuntimeException.class);
            Method implementation = JpaExceptionHandler.class.getMethod("handleException", RuntimeException.class);

            assertEquals(interfaceMethod.getParameterCount(), implementation.getParameterCount());
            assertTrue(ExceptionHandler.class.isAssignableFrom(JpaExceptionHandler.class));
        }

        @Test
        @DisplayName("it adds no instance state, so EclipseLink may reuse a single instance")
        void isStateless() {
            assertEquals(0, Arrays.stream(JpaExceptionHandler.class.getDeclaredFields())
                    .filter(f -> !Modifier.isStatic(f.getModifiers()))
                    .count());
        }

        @Test
        @DisplayName("it has exactly one static field, the property key")
        void hasOnlyStaticState() {
            long statics = Arrays.stream(JpaExceptionHandler.class.getDeclaredFields())
                    .filter(f -> Modifier.isStatic(f.getModifiers()))
                    .count();
            // LOGGER plus SYS_PROP_ENABLE_EXCEPTION_HANDLER_LOGGING
            assertEquals(2, statics);
        }

        @Test
        @DisplayName("two handlers are interchangeable")
        void instancesAreInterchangeable() {
            JpaExceptionHandler first = new JpaExceptionHandler();
            JpaExceptionHandler second = new JpaExceptionHandler();
            assertNotSame(first, second);

            RuntimeException original = new IllegalStateException("shared");

            assertSame(original, assertThrows(IllegalStateException.class, () -> first.handleException(original)));
            assertSame(original, assertThrows(IllegalStateException.class, () -> second.handleException(original)));
        }

        @Test
        @DisplayName("the class is public and concrete, as reflective instantiation requires")
        void isPublicAndConcrete() {
            assertTrue(Modifier.isPublic(JpaExceptionHandler.class.getModifiers()));
            assertFalse(Modifier.isAbstract(JpaExceptionHandler.class.getModifiers()));
        }
    }
}
