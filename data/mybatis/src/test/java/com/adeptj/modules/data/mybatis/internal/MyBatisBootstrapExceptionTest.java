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

package com.adeptj.modules.data.mybatis.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.Serial;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link MyBatisBootstrapException}, the wrapper thrown when the MyBatis config XML cannot be
 * read.
 */
@DisplayName("MyBatisBootstrapException")
class MyBatisBootstrapExceptionTest {

    private static final long serialVersionUID = 6412897480542683420L;

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        @DisplayName("the cause is kept and there is no message of its own")
        void keepsTheCause() {
            IOException cause = new IOException("Could not find resource META-INF/mybatis-config.xml");

            MyBatisBootstrapException thrown = new MyBatisBootstrapException(cause);

            assertSame(cause, thrown.getCause());
            // super(cause) builds the message from the cause's own toString()
            assertEquals("java.io.IOException: Could not find resource META-INF/mybatis-config.xml",
                    thrown.getMessage());
        }

        @Test
        @DisplayName("a null cause is accepted, which leaves both message and cause null")
        void acceptsANullCause() {
            MyBatisBootstrapException thrown = assertThrows(MyBatisBootstrapException.class,
                    () -> {
                        throw new MyBatisBootstrapException(null);
                    });

            assertNull(thrown.getCause());
            assertNull(thrown.getMessage());
        }

        @ParameterizedTest(name = "cause {0} is accepted")
        @ValueSource(classes = {IllegalArgumentException.class, IllegalStateException.class,
                IOException.class, NullPointerException.class, RuntimeException.class})
        void anyThrowableKindIsAccepted(Class<? extends Throwable> type) throws Exception {
            Throwable cause = type.getDeclaredConstructor(String.class).newInstance("wrapped");

            MyBatisBootstrapException thrown = new MyBatisBootstrapException(cause);

            assertSame(cause, thrown.getCause());
            assertEquals("wrapped", thrown.getCause().getMessage());
        }

        @Test
        @DisplayName("it is an unchecked exception, so the DS activation method needs no throws clause")
        void isUnchecked() {
            assertInstanceOf(RuntimeException.class, new MyBatisBootstrapException(new RuntimeException("x")));
        }

        @Test
        @DisplayName("it has exactly one constructor, taking a Throwable cause")
        void hasASingleConstructor() throws Exception {
            Constructor<?>[] constructors = MyBatisBootstrapException.class.getDeclaredConstructors();

            assertEquals(1, constructors.length);
            assertEquals(1, constructors[0].getParameterCount());
            assertEquals(Throwable.class, constructors[0].getParameterTypes()[0]);
            assertTrue(Modifier.isPublic(constructors[0].getModifiers()));
        }

        @Test
        @DisplayName("the class itself is package private, it is not part of any exported API")
        void isPackagePrivate() {
            int modifiers = MyBatisBootstrapException.class.getModifiers();

            assertFalse(Modifier.isPublic(modifiers));
            assertFalse(Modifier.isProtected(modifiers));
            assertFalse(Modifier.isPrivate(modifiers));
        }
    }

    @Nested
    @DisplayName("serialisation contract")
    class Serialisation {

        @Test
        @DisplayName("the declared serialVersionUID is the documented constant")
        void declaresTheSerialVersionUid() throws Exception {
            Field field = MyBatisBootstrapException.class.getDeclaredField("serialVersionUID");

            field.setAccessible(true);
            assertEquals(Long.TYPE, field.getType());
            assertTrue(Modifier.isStatic(field.getModifiers()));
            assertTrue(Modifier.isFinal(field.getModifiers()));
            assertEquals(serialVersionUID, field.getLong(null));
        }

        @Test
        @DisplayName("@Serial cannot be observed at runtime, so the field itself is the only evidence")
        void theSerialAnnotationIsNotRuntimeVisible() throws Exception {
            // java.io.Serial is SOURCE retained, so asserting isAnnotationPresent here could never succeed;
            // what can be asserted is why not, plus the field the annotation was applied to.
            assertEquals(RetentionPolicy.SOURCE,
                    java.util.Objects.requireNonNull(Serial.class.getAnnotation(Retention.class)).value());

            Field field = MyBatisBootstrapException.class.getDeclaredField("serialVersionUID");

            assertTrue(Modifier.isStatic(field.getModifiers()));
            assertTrue(Modifier.isFinal(field.getModifiers()));
        }

        @Test
        @DisplayName("serialVersionUID is the only declared field")
        void declaresNoState() {
            assertEquals(1, MyBatisBootstrapException.class.getDeclaredFields().length);
            assertEquals("serialVersionUID",
                    MyBatisBootstrapException.class.getDeclaredFields()[0].getName());
        }

        @Test
        @DisplayName("it declares no methods of its own, it is a pure marker wrapper")
        void declaresNoMethods() {
            assertEquals(0, Arrays.stream(MyBatisBootstrapException.class.getDeclaredMethods())
                    .filter(m -> !m.isSynthetic())
                    .count());
        }

        @Test
        @DisplayName("the superclass chain is RuntimeException, not a MyBatis exception type")
        void superclassChain() {
            assertEquals(RuntimeException.class, MyBatisBootstrapException.class.getSuperclass());
        }
    }

    @Nested
    @DisplayName("propagation")
    class Propagation {

        @Test
        @DisplayName("throwing it from an activation-style method leaves the original IOException reachable")
        void theOriginalIoExceptionStaysReachable() {
            IOException original = new IOException("stream closed");

            MyBatisBootstrapException thrown = assertThrows(MyBatisBootstrapException.class, () -> {
                try {
                    throw original;
                } catch (IOException ex) {
                    throw new MyBatisBootstrapException(ex);
                }
            });

            assertSame(original, thrown.getCause());
            assertSame(original, assertInstanceOf(IOException.class, thrown.getCause()));
        }

        @Test
        @DisplayName("the stack trace of the cause is preserved")
        void keepsTheCauseStackTrace() {
            IOException original = new IOException("boom");
            StackTraceElement[] before = original.getStackTrace();

            MyBatisBootstrapException thrown = new MyBatisBootstrapException(original);

            assertEquals(before.length, thrown.getCause().getStackTrace().length);
        }
    }
}
