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

package com.adeptj.modules.data.jpa.eclipselink.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ObjectStreamClass;
import java.io.Serializable;
import java.lang.reflect.Field;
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
 * Tests for {@link JpaBootstrapException}, the exception every {@code EntityManagerFactoryLifecycle}
 * bootstrap failure is funnelled into so that OSGi SCR refuses to register the component.
 */
@DisplayName("JpaBootstrapException")
class JpaBootstrapExceptionTest {

    private static final long SERIAL_VERSION_UID = 4572809035305367737L;

    @Nested
    @DisplayName("#JpaBootstrapException(String)")
    class MessageConstructor {

        @ParameterizedTest(name = "message=''{0}''")
        @ValueSource(strings = {
                "Persistence unit name is null",
                "Couldn't create EntityManagerFactory",
                "cannot locate META-INF/persistence.xml",
                "boom"
        })
        void keepsTheMessage(String message) {
            assertEquals(message, new JpaBootstrapException(message).getMessage());
        }

        @Test
        @DisplayName("a blank message is preserved verbatim, it is not normalised")
        void blankMessageIsPreservedVerbatim() {
            assertEquals("   ", new JpaBootstrapException("   ").getMessage());
        }

        @Test
        void aNullMessageIsAllowed() {
            assertNull(new JpaBootstrapException((String) null).getMessage());
        }

        @Test
        @DisplayName("there is no cause when only a message is supplied")
        void hasNoCause() {
            assertNull(new JpaBootstrapException("boom").getCause());
        }
    }

    @Nested
    @DisplayName("#JpaBootstrapException(Throwable)")
    class CauseConstructor {

        @Test
        void keepsTheCause() {
            Exception cause = new IllegalStateException("EMF is null");
            assertSame(cause, new JpaBootstrapException(cause).getCause());
        }

        @Test
        @DisplayName("the message is inherited from RuntimeException(Throwable), i.e. cause.toString()")
        void messageIsTheCausesToString() {
            IllegalStateException cause = new IllegalStateException("EMF is null");
            JpaBootstrapException thrown = new JpaBootstrapException(cause);
            assertEquals(cause.toString(), thrown.getMessage());
            assertTrue(thrown.getMessage().contains("EMF is null"), thrown.getMessage());
        }

        @Test
        @DisplayName("the original stack trace of the cause survives the wrapping")
        void preservesTheCausesStackTrace() {
            IllegalStateException cause = new IllegalStateException("EMF is null");
            StackTraceElement[] original = cause.getStackTrace();
            assertTrue(original.length > 0, "the cause was created inside the test, so it must be traced");

            JpaBootstrapException thrown = new JpaBootstrapException(cause);

            assertArrayEquals(original, thrown.getCause().getStackTrace());
        }

        @Test
        void aNullCauseIsAllowed() {
            JpaBootstrapException thrown = new JpaBootstrapException((Throwable) null);
            assertNull(thrown.getCause());
            assertNull(thrown.getMessage());
        }

        @ParameterizedTest(name = "cause={0}")
        @ValueSource(classes = {IllegalArgumentException.class, IllegalStateException.class,
                RuntimeException.class, NullPointerException.class, UnsupportedOperationException.class})
        void anyThrowableKindIsAccepted(Class<? extends Throwable> type) throws Exception {
            Throwable cause = type.getDeclaredConstructor(String.class).newInstance("wrapped");

            JpaBootstrapException thrown = new JpaBootstrapException(cause);

            assertSame(cause, thrown.getCause());
            assertEquals("wrapped", thrown.getCause().getMessage());
        }
    }

    @Nested
    @DisplayName("type contract")
    class TypeContract {

        @Test
        @DisplayName("it is unchecked, so it can escape the @Activate constructor")
        void isUnchecked() {
            assertInstanceOf(RuntimeException.class, new JpaBootstrapException("boom"));
        }

        @Test
        @DisplayName("RuntimeException is the direct parent")
        void hasRuntimeExceptionAsParent() {
            assertEquals(RuntimeException.class, JpaBootstrapException.class.getSuperclass());
        }

        @Test
        @DisplayName("it is not a jakarta.persistence.PersistenceException")
        void isNotAJpaPersistenceException() {
            assertFalse(jakarta.persistence.PersistenceException.class
                    .isAssignableFrom(JpaBootstrapException.class));
        }

        @Test
        @DisplayName("throwing it out of a lambda does not require a declared exception")
        void isThrowableWithoutDeclaration() {
            Runnable r = () -> {
                throw new JpaBootstrapException("boom");
            };
            assertThrows(JpaBootstrapException.class, r::run);
        }

        @Test
        @DisplayName("the declared serialVersionUID is the one the JVM computes")
        void declaresItsSerialVersionUid() {
            assertEquals(SERIAL_VERSION_UID,
                    ObjectStreamClass.lookup(JpaBootstrapException.class).getSerialVersionUID());
        }

        @Test
        @DisplayName("it stays Serializable through Throwable")
        void remainsSerializable() {
            assertInstanceOf(Serializable.class, new JpaBootstrapException("boom"));
            assertEquals("com.adeptj.modules.data.jpa.eclipselink.internal.JpaBootstrapException",
                    ObjectStreamClass.lookup(JpaBootstrapException.class).getName());
        }

        @Test
        @DisplayName("serialVersionUID is its only declared state")
        void addsNoInstancestate() {
            Field[] fields = JpaBootstrapException.class.getDeclaredFields();
            assertEquals(1, fields.length);
            Field uid = fields[0];
            assertEquals("serialVersionUID", uid.getName());
            assertEquals(long.class, uid.getType());
            assertTrue(Modifier.isStatic(uid.getModifiers()));
            assertTrue(Modifier.isFinal(uid.getModifiers()));
        }

        @Test
        @DisplayName("it declares exactly the two documented constructors")
        void declaresExactlyTwoConstructors() {
            assertEquals(2, JpaBootstrapException.class.getDeclaredConstructors().length);
        }
    }
}
