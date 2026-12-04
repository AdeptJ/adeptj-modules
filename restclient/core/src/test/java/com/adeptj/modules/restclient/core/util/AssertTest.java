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

package com.adeptj.modules.restclient.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link Assert}.
 *
 * <p>Messages are always run through {@link java.util.Formatter}, so a message that merely contains a
 * {@code %} is not safe: the format exception replaces the intended
 * {@link IllegalArgumentException}. That behaviour is pinned down below.</p>
 */
@DisplayName("Assert")
class AssertTest {

    @Nested
    @DisplayName("#isTrue(boolean, String, Object...)")
    class IsTrue {

        @Test
        @DisplayName("a true expression is silent")
        void passingExpressionIsSilent() {
            assertDoesNotThrow(() -> Assert.isTrue(true, "should not be raised"));
        }

        @Test
        @DisplayName("a false expression raises IllegalArgumentException carrying the message")
        void failingExpressionThrows() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> Assert.isTrue(false, "must be true"));
            assertEquals("must be true", thrown.getMessage());
            assertNull(thrown.getCause());
            assertEquals(IllegalArgumentException.class, thrown.getClass());
        }

        @ParameterizedTest(name = "{0} formatted with {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                'plain message'   | '<none>'        | 'plain message'
                'invalid %s'      | 'ftp'           | 'invalid ftp'
                '%s and %s'       | 'a|b'           | 'a and b'
                'count is %s'     | '42'            | 'count is 42'
                'only %s'         | 'a|b|c'         | 'only a'
                """)
        @DisplayName("the message is a format pattern applied to the varargs")
        void formatsTheMessage(String message, String args, String expected) {
            IllegalArgumentException thrown = "<none>".equals(args)
                    ? assertThrows(IllegalArgumentException.class, () -> Assert.isTrue(false, message))
                    : assertThrows(IllegalArgumentException.class,
                    () -> Assert.isTrue(false, message, (Object[]) args.split("\\|")));
            assertEquals(expected, thrown.getMessage());
        }

        @ParameterizedTest(name = "'{0}' escapes as {1}")
        @CsvSource(delimiter = '|', textBlock = """
                'completion is 100%d now' | 'java.util.IllegalFormatConversionException'
                'no value for %d here'    | 'java.util.MissingFormatArgumentException'
                'completion is 100% sure' | 'java.util.FormatFlagsConversionMismatchException'
                """)
        @DisplayName("SUSPECTED BUG: a percent sign in the message replaces IllegalArgumentException")
        void formatProblemsEscapeAsAnotherException(String message, String expectedException) {
            Class<?> expected = loadClass(expectedException);
            // 'no value for %d' is deliberately given no argument, the other two get a String
            RuntimeException thrown = message.startsWith("no value")
                    ? assertThrows(RuntimeException.class, () -> Assert.isTrue(false, message))
                    : assertThrows(RuntimeException.class, () -> Assert.isTrue(false, message, "abc"));
            assertEquals(expected, thrown.getClass());
        }

        @Test
        @DisplayName("a true expression never reaches the formatter, even a broken one")
        void formatterIsNotInvokedOnSuccess() {
            assertDoesNotThrow(() -> Assert.isTrue(true, "100%d broken"));
        }
    }

    @Nested
    @DisplayName("#notNull(Object, String)")
    class NotNull {

        @ParameterizedTest
        @ValueSource(strings = {"value", " ", "null", "0"})
        @DisplayName("any non null reference passes")
        void nonNullPasses(String value) {
            assertDoesNotThrow(() -> Assert.notNull(value, "must not be null"));
        }

        @Test
        @DisplayName("null raises IllegalArgumentException with the given message")
        void nullThrows() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> Assert.notNull(null, "URI can't be null!"));
            assertEquals("URI can't be null!", thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("non-string objects also pass the check")
        void acceptsAnyObjectType() {
            assertDoesNotThrow(() -> Assert.notNull(new Object(), "obj"));
            assertDoesNotThrow(() -> Assert.notNull(Integer.valueOf(0), "obj"));
            assertDoesNotThrow(() -> Assert.notNull(Optional.empty(), "obj"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null message turns the assertion into a NullPointerException")
        void nullMessageBlowsUpInTheFormatter() {
            assertThrows(NullPointerException.class, () -> Assert.notNull(null, null));
        }
    }

    @Nested
    @DisplayName("#newIAE(String, Object...)")
    class NewIAE {

        @Test
        @DisplayName("builds the exception instead of throwing it")
        void buildsWithoutThrowing() {
            IllegalArgumentException created = Assert.newIAE("plain");
            assertEquals("plain", created.getMessage());
            assertNull(created.getCause());
        }

        @ParameterizedTest(name = "{0} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                'invalid URI scheme %s'    | 'ftp'          | 'invalid URI scheme ftp'
                'unsupported URI %s'       | 'http:///api'  | 'unsupported URI http:///api'
                'no specifier'             | 'ignored'      | 'no specifier'
                """)
        void formatsArguments(String message, String argument, String expected) {
            assertEquals(expected, Assert.newIAE(message, argument).getMessage());
        }

        @Test
        @DisplayName("surplus arguments are ignored by the formatter")
        void surplusArgumentsAreIgnored() {
            assertEquals("only a", Assert.newIAE("only %s", "a", "b", "c").getMessage());
        }

        @Test
        @DisplayName("the produced exception is throwable by the caller")
        void producedExceptionIsThrowable() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> {
                        throw Assert.newIAE("boom %s", "here");
                    });
            assertEquals("boom here", thrown.getMessage());
        }

        @Test
        @DisplayName("no cause is ever attached")
        void neverHasACause() {
            assertNull(Assert.newIAE("x").getCause());
            assertNull(Assert.newIAE("x", "arg").getCause());
        }
    }

    private static Class<?> loadClass(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
