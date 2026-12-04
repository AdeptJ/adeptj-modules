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

package com.adeptj.modules.jaxrs.resteasy.exceptionmapper;

import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ErrorMessage}.
 */
@DisplayName("ErrorMessage")
class ErrorMessageTest {

    private static final String DEFAULT_MSG = "Unexpected error, we are looking into it. Please try again later!!";

    @Nested
    @DisplayName("#getStatus()")
    class Status {

        @ParameterizedTest(name = "sendExceptionTrace={0}, message=\"{1}\" always reports 500")
        @CsvSource({"true, boom", "false, boom", "true, ''", "false, ''"})
        void isAlwaysInternalServerErrorCode(boolean sendExceptionTrace, String message) {
            assertEquals(500, new ErrorMessage(new RuntimeException(message), DEFAULT_MSG, sendExceptionTrace).getStatus());
        }

        @Test
        @DisplayName("the constant used is Response.Status.INTERNAL_SERVER_ERROR")
        void usesTheJaxrsStatusConstant() {
            ErrorMessage errorMessage = new ErrorMessage(new RuntimeException("x"), DEFAULT_MSG, false);
            assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), errorMessage.getStatus());
            assertEquals(500, errorMessage.getStatus());
        }
    }

    @Nested
    @DisplayName("#getMessage()")
    class Message {

        @Test
        @DisplayName("with trace enabled the exception message is sent verbatim")
        void sendsTheExceptionMessage() {
            ErrorMessage errorMessage = new ErrorMessage(new IllegalStateException("resource not found"),
                    DEFAULT_MSG, true);
            assertEquals("resource not found", errorMessage.getMessage());
        }

        @Test
        @DisplayName("an empty message falls back to the exception class name")
        void emptyMessageFallsBackToClassName() {
            ErrorMessage errorMessage = new ErrorMessage(new IllegalStateException(""), DEFAULT_MSG, true);
            assertEquals(IllegalStateException.class.getName(), errorMessage.getMessage());
        }

        @Test
        @DisplayName("a null message falls back to the exception class name")
        void nullMessageFallsBackToClassName() {
            ErrorMessage errorMessage = new ErrorMessage(new NullPointerException(), DEFAULT_MSG, true);
            assertEquals(NullPointerException.class.getName(), errorMessage.getMessage());
        }

        @Test
        @DisplayName("a whitespace only message is NOT empty and is kept as is")
        void whitespaceMessageIsKept() {
            assertEquals(" ", new ErrorMessage(new RuntimeException(" "), DEFAULT_MSG, true).getMessage());
        }

        @Test
        @DisplayName("with trace disabled the configured default message is sent")
        void sendsTheDefaultMessage() {
            ErrorMessage errorMessage = new ErrorMessage(new IllegalStateException("secret detail"), DEFAULT_MSG, false);
            assertEquals(DEFAULT_MSG, errorMessage.getMessage());
        }

        @Test
        @DisplayName("the default message is used untouched, even when it is null")
        void defaultMessageIsPassedThroughUntouched() {
            assertNull(new ErrorMessage(new RuntimeException("boom"), null, false).getMessage());
        }

        @Test
        @DisplayName("with trace disabled the exception message never leaks")
        void sensitiveMessageIsHidden() {
            ErrorMessage errorMessage = new ErrorMessage(
                    new IllegalStateException("jdbc://user:password@host"), DEFAULT_MSG, false);
            assertTrue(errorMessage.getMessage().indexOf("password") < 0, errorMessage.getMessage());
        }

        @ParameterizedTest(name = "{0} keeps its own message")
        @CsvSource({
                "java.lang.IllegalArgumentException",
                "java.io.IOException",
                "java.util.concurrent.TimeoutException",
                "java.lang.IllegalStateException"
        })
        void worksForAnyExceptionType(String className) throws Exception {
            Exception ex = (Exception) Class.forName(className).getConstructor(String.class).newInstance("boom");
            ErrorMessage errorMessage = new ErrorMessage(ex, DEFAULT_MSG, true);
            assertEquals("boom", errorMessage.getMessage());
            assertEquals(500, errorMessage.getStatus());
        }

        @Test
        @DisplayName("an exception whose message comes from its cause is reported through toString")
        void wrappedIoExceptionReportsTheCauseToString() {
            UncheckedIOException wrapped = new UncheckedIOException(new IOException("disk full"));
            ErrorMessage errorMessage = new ErrorMessage(wrapped, DEFAULT_MSG, true);
            assertEquals(wrapped.getMessage(), errorMessage.getMessage());
            assertEquals("java.io.IOException: disk full", errorMessage.getMessage());
            assertArrayEquals(wrapped.getStackTrace(), errorMessage.getStackTrace());
        }

        @Test
        @DisplayName("checked exceptions are handled like any other exception")
        void checkedExceptionsAreHandled() {
            ErrorMessage timeout = new ErrorMessage(new TimeoutException("slow"), DEFAULT_MSG, true);
            assertEquals("slow", timeout.getMessage());
            assertEquals(500, timeout.getStatus());
        }
    }

    @Nested
    @DisplayName("#getStackTrace()")
    class StackTrace {

        private final RuntimeException exception = new RuntimeException("boom");

        @Test
        @DisplayName("the full trace is exposed when requested")
        void exposesTheTrace() {
            ErrorMessage errorMessage = new ErrorMessage(this.exception, DEFAULT_MSG, true);
            assertArrayEquals(this.exception.getStackTrace(), errorMessage.getStackTrace());
            assertTrue(errorMessage.getStackTrace().length > 0, "the constructing test frame must be present");
        }

        @Test
        @DisplayName("an exception with no frames yields an empty array, not null")
        void emptyTraceStaysEmpty() {
            RuntimeException withoutTrace = new RuntimeException("inner") {
                @Override
                public synchronized Throwable fillInStackTrace() {
                    return this;
                }
            };
            ErrorMessage errorMessage = new ErrorMessage(withoutTrace, DEFAULT_MSG, true);
            assertEquals(0, errorMessage.getStackTrace().length);
        }

        @Test
        @DisplayName("no trace is captured when disabled, so nothing can leak")
        void traceIsNullWhenDisabled() {
            assertNull(new ErrorMessage(this.exception, DEFAULT_MSG, false).getStackTrace());
        }

        @Test
        @DisplayName("the captured array is exposed as is, it is never defensively copied")
        void traceIsNotDefensivelyCopied() {
            ErrorMessage errorMessage = new ErrorMessage(this.exception, DEFAULT_MSG, true);
            assertSame(errorMessage.getStackTrace(), errorMessage.getStackTrace());
        }
    }
}
