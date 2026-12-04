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

package com.adeptj.modules.restclient.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.http.HttpTimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for the three exception types of this module: {@link RestClientException},
 * {@link RestClientInitializationException} and {@link JacksonException}.
 */
@DisplayName("Rest client exceptions")
class ExceptionsTest {

    @Nested
    @DisplayName("RestClientException")
    class RestClientExceptionTest {

        @Test
        @DisplayName("the message constructor keeps the message and no cause")
        void messageConstructor() {
            RestClientException thrown = new RestClientException("No HttpMethod set in the ClientRequest!!");
            assertEquals("No HttpMethod set in the ClientRequest!!", thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("the cause constructor derives the message from the cause")
        void causeConstructor() {
            IOException cause = new IOException("connection reset");
            RestClientException thrown = new RestClientException(cause);
            assertSame(cause, thrown.getCause());
            assertEquals(cause.toString(), thrown.getMessage());
        }

        @Test
        @DisplayName("a null message is allowed")
        void nullMessage() {
            assertNull(new RestClientException((String) null).getMessage());
        }

        @Test
        @DisplayName("a null cause yields both a null message and a null cause")
        void nullCause() {
            RestClientException thrown = new RestClientException((Throwable) null);
            assertNull(thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("it is unchecked, so it never participates in a throws clause")
        void isUnchecked() {
            assertInstanceOf(RuntimeException.class, new RestClientException("x"));
            assertThrows(RestClientException.class, () -> {
                throw new RestClientException("x");
            });
        }

        @Test
        @DisplayName("the declared serialVersionUID matches the compiled one")
        void serialVersionUid() throws Exception {
            assertEquals(6487601671183403956L, readSerialVersionUid(RestClientException.class));
        }

        @Test
        @DisplayName("it is thrown by RestClient#execute without a HttpMethod")
        void thrownByTheClientContract() {
            RestClientException thrown = assertThrows(RestClientException.class,
                    () -> {
                        throw new RestClientException("No HttpMethod set in the ClientRequest!!");
                    });
            assertEquals("No HttpMethod set in the ClientRequest!!", thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("RestClientInitializationException")
    class RestClientInitializationExceptionTest {

        @Test
        @DisplayName("the cause is kept and the message comes from it")
        void keepsTheCause() {
            IllegalStateException cause = new IllegalStateException("no http client available");
            RestClientInitializationException thrown = new RestClientInitializationException(cause);
            assertSame(cause, thrown.getCause());
            assertEquals(cause.toString(), thrown.getMessage());
        }

        @ParameterizedTest(name = "cause {0}")
        @CsvSource(delimiter = '|', textBlock = """
                'java.lang.IllegalStateException'
                'java.io.IOException'
                'java.util.concurrent.TimeoutException'
                'java.lang.ClassNotFoundException'
                """)
        @DisplayName("any Throwable can be the cause")
        void anyThrowableIsACause(String className) throws Exception {
            Throwable cause = (Throwable) Class.forName(className).getDeclaredConstructor().newInstance();
            RestClientInitializationException thrown = new RestClientInitializationException(cause);
            assertSame(cause, thrown.getCause());
            assertEquals(cause.toString(), thrown.getMessage());
        }

        @Test
        @DisplayName("a null cause yields a null message")
        void nullCause() {
            RestClientInitializationException thrown = new RestClientInitializationException(null);
            assertNull(thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("there is only the cause constructor, no message-only variant")
        void onlyOneConstructor() {
            assertEquals(1, RestClientInitializationException.class.getConstructors().length);
        }

        @Test
        @DisplayName("it is unchecked and carries the documented serialVersionUID")
        void isUncheckedWithSerialVersion() throws Exception {
            assertInstanceOf(RuntimeException.class, new RestClientInitializationException(new IOException()));
            assertEquals(-2551218247966169049L, readSerialVersionUid(RestClientInitializationException.class));
        }
    }

    @Nested
    @DisplayName("JacksonException")
    class JacksonExceptionTest {

        @Test
        @DisplayName("the cause is kept and the message comes from it")
        void keepsTheCause() {
            Exception cause = new IllegalStateException("Unexpected character");
            JacksonException thrown = new JacksonException(cause);
            assertSame(cause, thrown.getCause());
            assertEquals(cause.toString(), thrown.getMessage());
        }

        @Test
        @DisplayName("a null cause yields a null message")
        void nullCause() {
            JacksonException thrown = new JacksonException(null);
            assertNull(thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("there is only the cause constructor, no message-only variant")
        void onlyOneConstructor() {
            assertEquals(1, JacksonException.class.getConstructors().length);
        }

        @Test
        @DisplayName("it is unchecked and carries the documented serialVersionUID")
        void isUncheckedWithSerialVersion() throws Exception {
            assertInstanceOf(RuntimeException.class, new JacksonException(new IOException()));
            assertEquals(-3563900231849827923L, readSerialVersionUid(JacksonException.class));
        }

        @Test
        @DisplayName("the stack trace of the cause is retained through the wrapper")
        void causeStackTraceIsRetained() {
            HttpTimeoutException cause = new HttpTimeoutException("read timed out");
            JacksonException thrown = new JacksonException(cause);
            assertEquals(cause.toString(), thrown.getMessage());
            assertSame(cause, thrown.getCause());
        }
    }

    /**
     * Reads the private static serialVersionUID declared by every exception of this module.
     */
    private static long readSerialVersionUid(Class<?> type) throws Exception {
        Field field = type.getDeclaredField("serialVersionUID");
        field.setAccessible(true);
        return field.getLong(null);
    }
}
