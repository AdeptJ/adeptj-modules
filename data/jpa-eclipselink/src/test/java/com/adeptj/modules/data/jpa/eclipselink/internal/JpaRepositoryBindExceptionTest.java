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
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JpaRepositoryBindException}, thrown by
 * {@code EntityManagerFactoryLifecycle#bindJpaRepository} when a registered
 * {@code JpaRepository} is not an {@code AbstractJpaRepository} and therefore cannot receive the
 * {@code EntityManagerFactory}.
 */
@DisplayName("JpaRepositoryBindException")
class JpaRepositoryBindExceptionTest {

    static final long SERIAL_VERSION_UID = -2925830631166038486L;

    static final String BIND_MSG = "The repository instance must extend AbstractJpaRepository!";

    @Nested
    @DisplayName("#JpaRepositoryBindException(String)")
    class MessageConstructor {

        @ParameterizedTest(name = "message=''{0}''")
        @ValueSource(strings = {BIND_MSG, "boom", "x"})
        void keepsTheMessage(String message) {
            assertEquals(message, new JpaRepositoryBindException(message).getMessage());
        }

        @Test
        @DisplayName("the production message is used verbatim")
        void productionMessage() {
            assertEquals("The repository instance must extend AbstractJpaRepository!",
                    new JpaRepositoryBindException(BIND_MSG).getMessage());
        }

        @Test
        void aNullMessageIsAllowed() {
            assertNull(new JpaRepositoryBindException(null).getMessage());
        }

        @Test
        @DisplayName("there is never a cause: the class has no Throwable constructor")
        void neverHasACause() {
            assertNull(new JpaRepositoryBindException(BIND_MSG).getCause());
        }
    }

    @Nested
    @DisplayName("type contract")
    class TypeContract {

        @Test
        @DisplayName("it is unchecked, so it propagates out of the OSGi bind method")
        void isUnchecked() {
            assertInstanceOf(RuntimeException.class, new JpaRepositoryBindException(BIND_MSG));
            assertEquals(RuntimeException.class, JpaRepositoryBindException.class.getSuperclass());
        }

        @Test
        @DisplayName("a bind failure reaches the caller unchanged")
        void propagatesOutOfABindLikeLambda() {
            Runnable bind = () -> {
                throw new JpaRepositoryBindException(BIND_MSG);
            };
            JpaRepositoryBindException thrown = assertThrows(JpaRepositoryBindException.class, bind::run);
            assertEquals(BIND_MSG, thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("the declared serialVersionUID is the one the JVM computes")
        void declaresItsSerialVersionUid() {
            assertEquals(SERIAL_VERSION_UID,
                    ObjectStreamClass.lookup(JpaRepositoryBindException.class).getSerialVersionUID());
        }

        @Test
        @DisplayName("it stays Serializable through Throwable")
        void remainsSerializable() {
            assertInstanceOf(Serializable.class, new JpaRepositoryBindException(BIND_MSG));
        }

        @Test
        @DisplayName("serialVersionUID is its only declared state")
        void addsNoInstanceState() {
            Field[] fields = JpaRepositoryBindException.class.getDeclaredFields();
            assertEquals(1, fields.length);
            assertEquals("serialVersionUID", fields[0].getName());
            assertTrue(Modifier.isStatic(fields[0].getModifiers())
                    && Modifier.isFinal(fields[0].getModifiers()));
        }

        @Test
        @DisplayName("it exposes only the package private String constructor")
        void declaresExactlyOneConstructor() {
            Constructor<?>[] constructors = JpaRepositoryBindException.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertEquals(1, constructors[0].getParameterCount());
            assertEquals(String.class, constructors[0].getParameterTypes()[0]);
        }
    }
}
