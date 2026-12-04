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

package com.adeptj.modules.data.mongodb.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link MongoRepositoryBindException}, the unchecked signal thrown out of a dynamic
 * {@code @Reference} bind method when a repository cannot be wired.
 */
@DisplayName("MongoRepositoryBindException")
class MongoRepositoryBindExceptionTest {

    private static MongoRepositoryBindException exception(String message) {
        return new MongoRepositoryBindException(message);
    }

    @Nested
    @DisplayName("#getMessage()")
    class Message {

        @ParameterizedTest(name = "the message \"{0}\" round trips unchanged")
        @CsvSource(delimiter = '|', value = {
                "The repository instance must extend AbstractMongoRepository!",
                "MongoRepository service properties [mongodb.database.name] can't be empty"
        })
        void keepsTheMessageVerbatim(String message) {
            assertEquals(message, exception(message).getMessage());
        }

        @Test
        @DisplayName("a null message is allowed and reported as null")
        void allowsANullMessage() {
            assertNull(exception(null).getMessage());
        }

        @Test
        void allowsAnEmptyMessage() {
            assertEquals("", exception("").getMessage());
        }

        @ParameterizedTest(name = "a message of length {0} is preserved")
        @ValueSource(ints = {1, 2, 500, 4096})
        void preservesLongMessages(int length) {
            assertEquals(length, exception("x".repeat(length)).getMessage().length());
        }

        @Test
        @DisplayName("the message is not trimmed or normalised")
        void doesNotTrimTheMessage() {
            assertEquals("  padded  ", exception("  padded  ").getMessage());
        }
    }

    @Nested
    @DisplayName("exception type")
    class Type {

        @Test
        @DisplayName("it is unchecked, so a failing bind needs no throws clause")
        void isUnchecked() {
            assertInstanceOf(RuntimeException.class, exception("boom"));
        }

        @Test
        @DisplayName("it propagates out of a Runnable, which is how SCR sees it from a bind method")
        void propagatesOutOfAnUntypedCallback() {
            assertThrows(MongoRepositoryBindException.class, () -> {
                Runnable bind = () -> {
                    throw exception("boom");
                };
                bind.run();
            });
        }

        @Test
        @DisplayName("the cause is always null because only a message constructor exists")
        void hasNoCause() {
            assertNull(exception("boom").getCause());
        }

        @Test
        @DisplayName("SUSPECTED BUG: no (String, Throwable) constructor, so a wrapped failure loses its cause")
        void exposesOnlyAMessageConstructor() {
            Constructor<?>[] constructors = MongoRepositoryBindException.class.getDeclaredConstructors();

            assertEquals(1, constructors.length);
            assertEquals(1, constructors[0].getParameterCount());
            assertEquals(String.class, constructors[0].getParameterTypes()[0]);
        }

        @Test
        @DisplayName("the class is package private, so it cannot leak out of the bundle")
        void isPackagePrivate() {
            int modifiers = MongoRepositoryBindException.class.getModifiers();

            assertFalse(Modifier.isPublic(modifiers));
            assertFalse(Modifier.isProtected(modifiers));
            assertFalse(Modifier.isPrivate(modifiers));
        }

        @Test
        void extendsRuntimeExceptionDirectly() {
            assertEquals(RuntimeException.class, MongoRepositoryBindException.class.getSuperclass());
        }
    }

    @Nested
    @DisplayName("serialisation")
    class Serialisation {

        @Test
        @DisplayName("a declared serialVersionUID keeps the class deserialisable across rebuilds")
        void declaresAStableSerialVersionUid() throws Exception {
            var field = MongoRepositoryBindException.class.getDeclaredField("serialVersionUID");

            field.setAccessible(true);
            assertTrue(java.lang.reflect.Modifier.isStatic(field.getModifiers()));
            assertEquals(3779590349492477453L, field.getLong(null));
        }

        @Test
        @DisplayName("the message survives a Java serialisation round trip")
        void survivesSerialisation() throws Exception {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(exception("bind rejected"));
            }

            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                MongoRepositoryBindException restored = (MongoRepositoryBindException) in.readObject();

                assertEquals("bind rejected", restored.getMessage());
                assertNull(restored.getCause());
            }
        }

        @Test
        @DisplayName("the stack trace records where the exception was created, not where it was thrown")
        void recordsTheCreationFrame() {
            MongoRepositoryBindException thrown = throwFromHere();

            // Throwable captures the stack at construction time, which here is the exception(String) factory.
            assertEquals(MongoRepositoryBindExceptionTest.class.getName(),
                    thrown.getStackTrace()[0].getClassName());
            assertEquals("exception", thrown.getStackTrace()[0].getMethodName());
            assertEquals("throwFromHere", thrown.getStackTrace()[1].getMethodName());
        }

        @Test
        @DisplayName("constructing at the throw site records that frame instead")
        void recordsTheInlineConstructionFrame() {
            MongoRepositoryBindException thrown = inlineThrow();

            assertEquals("inlineThrow", thrown.getStackTrace()[0].getMethodName());
        }

        private MongoRepositoryBindException inlineThrow() {
            try {
                throw new MongoRepositoryBindException("trace me");
            } catch (MongoRepositoryBindException e) {
                return e;
            }
        }

        private MongoRepositoryBindException throwFromHere() {
            try {
                throw exception("trace me");
            } catch (MongoRepositoryBindException e) {
                return e;
            }
        }
    }

    @Nested
    @DisplayName("usage as a bind failure signal")
    class Usage {

        @Test
        @DisplayName("catching RuntimeException catches it, so SCR sees a generic bind failure")
        void isCatchableAsRuntimeException() {
            RuntimeException caught = assertThrows(RuntimeException.class, () -> {
                throw exception("boom");
            });

            assertInstanceOf(MongoRepositoryBindException.class, caught);
        }

        @Test
        @DisplayName("equality is identity: two failures with the same message are not equal")
        void equalityIsIdentity() {
            MongoRepositoryBindException one = exception("same");
            MongoRepositoryBindException other = exception("same");

            assertEquals(one, one);
            assertFalse(one.equals(other));
        }

        @Test
        @DisplayName("throwing and swallowing it is side effect free")
        void throwingIsSideEffectFree() {
            assertDoesNotThrow(() -> {
                try {
                    throw exception("ignored");
                } catch (MongoRepositoryBindException expected) {
                    assertEquals("ignored", expected.getMessage());
                }
            });
        }
    }
}
