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

package com.adeptj.modules.security.oauth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link OAuthProviderException} and its subtype {@link NoSuchOAuthProviderException}.
 *
 * <p>{@code OAuthProviderImpl} wraps <em>every</em> failure of the scribejava call in this exception,
 * so what a caller finally sees - message and cause - is decided here.</p>
 */
@DisplayName("OAuthProviderException")
class OAuthProviderExceptionTest {

    private static final String MESSAGE = "OAuth2 provider is not reachable";

    @Nested
    @DisplayName("#OAuthProviderException(String)")
    class MessageOnly {

        @Test
        @DisplayName("keeps the message and has no cause")
        void keepsTheMessage() {
            OAuthProviderException exception = new OAuthProviderException(MESSAGE);
            assertEquals(MESSAGE, exception.getMessage());
            assertNull(exception.getCause());
        }

        @Test
        @DisplayName("is unchecked, so it can escape a lambda and an interface method without a throws clause")
        void isUnchecked() {
            assertTrue(RuntimeException.class.isAssignableFrom(OAuthProviderException.class));
            assertThrows(OAuthProviderException.class, () -> {
                throw new OAuthProviderException(MESSAGE);
            });
        }

        @Test
        @DisplayName("a null message is accepted, so the caller may get nothing to log")
        void nullMessageIsAccepted() {
            OAuthProviderException exception = new OAuthProviderException(null);
            assertNull(exception.getMessage());
        }

        @Test
        @DisplayName("toString is the inherited one, so the message is not duplicated or rewritten")
        void toStringComesFromThrowable() {
            OAuthProviderException exception = new OAuthProviderException(MESSAGE);
            assertEquals("com.adeptj.modules.security.oauth.OAuthProviderException: " + MESSAGE,
                    exception.toString());
        }
    }

    @Nested
    @DisplayName("#OAuthProviderException(String, Throwable)")
    class WithCause {

        @Test
        @DisplayName("keeps message and cause apart, the cause is not folded into the message")
        void keepsMessageAndCauseApart() {
            IOException cause = new IOException("connection reset");
            OAuthProviderException exception = new OAuthProviderException(MESSAGE, cause);
            assertEquals(MESSAGE, exception.getMessage());
            assertSame(cause, exception.getCause());
        }

        @Test
        @DisplayName("no suppressed exceptions are added")
        void nothingIsSuppressed() {
            OAuthProviderException exception = new OAuthProviderException(MESSAGE, new IOException("x"));
            assertArrayEquals(new Throwable[0], exception.getSuppressed());
        }

        @Test
        @DisplayName("the wrapper's stack trace starts where it was built, the origin survives only in the cause")
        void stackTraceStartsAtTheWrapSite() {
            IOException cause = new IOException("connection reset");
            OAuthProviderException exception = new OAuthProviderException(MESSAGE, cause);
            assertEquals(getClass().getName(), exception.getStackTrace()[0].getClassName());
            assertEquals(getClass().getName(), cause.getStackTrace()[0].getClassName());
        }
    }

    @Nested
    @DisplayName("NoSuchOAuthProviderException")
    class NoSuchProvider {

        @Test
        @DisplayName("is an OAuthProviderException, so one catch covers both")
        void isAnOAuthProviderException() {
            NoSuchOAuthProviderException exception = new NoSuchOAuthProviderException("no such provider");
            assertInstanceOf(OAuthProviderException.class, exception);
            OAuthProviderException thrown = assertThrows(OAuthProviderException.class, () -> {
                throw exception;
            });
            assertSame(exception, thrown);
        }

        @Test
        @DisplayName("has only the message constructor, it cannot carry a cause")
        void messageConstructorOnly() {
            Constructor<?>[] constructors = NoSuchOAuthProviderException.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertEquals(1, constructors[0].getParameterCount());
            assertEquals(MESSAGE, new NoSuchOAuthProviderException(MESSAGE).getMessage());
        }

        @Test
        @DisplayName("adds no state of its own")
        void addsNoState() {
            assertEquals(0, NoSuchOAuthProviderException.class.getDeclaredFields().length);
            assertEquals(0, OAuthProviderException.class.getDeclaredFields().length);
        }
    }

    @Nested
    @DisplayName("type contract")
    class TypeContract {

        @Test
        @DisplayName("both are public, non final and have public constructors")
        void publicTypes() {
            for (Class<?> type : new Class<?>[]{OAuthProviderException.class,
                    NoSuchOAuthProviderException.class}) {
                assertTrue(Modifier.isPublic(type.getModifiers()), type.getName());
                for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                    assertTrue(Modifier.isPublic(constructor.getModifiers()), type.getName());
                }
            }
            assertFalse(Modifier.isFinal(OAuthProviderException.class.getModifiers()),
                    "callers may map it to a more specific JAX-RS exception");
        }
    }
}
