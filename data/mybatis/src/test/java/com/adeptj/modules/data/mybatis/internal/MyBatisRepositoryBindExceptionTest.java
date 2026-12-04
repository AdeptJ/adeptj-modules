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

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link MyBatisRepositoryBindException}, thrown by
 * {@code MyBatisLifecycle#bindMyBatisRepository} for a repository that is not an
 * {@code AbstractMyBatisRepository}.
 */
@DisplayName("MyBatisRepositoryBindException")
class MyBatisRepositoryBindExceptionTest {

    private static final long serialVersionUID = -3076802452995055058L;

    /** The exact message the lifecycle throws; it is the operator-facing explanation. */
    static final String MESSAGE = "The repository instance must extend AbstractMyBatisRepository!";

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        @DisplayName("the message is kept verbatim and there is no cause")
        void keepsTheMessage() {
            MyBatisRepositoryBindException thrown = new MyBatisRepositoryBindException(MESSAGE);

            assertEquals(MESSAGE, thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("a null message is allowed")
        void allowsANullMessage() {
            assertNull(new MyBatisRepositoryBindException(null).getMessage());
        }

        @Test
        @DisplayName("an empty message is allowed")
        void allowsAnEmptyMessage() {
            assertEquals("", new MyBatisRepositoryBindException("").getMessage());
        }

        @Test
        @DisplayName("the toString is the class name plus the message")
        void toStringUsesTheClassName() {
            assertEquals("com.adeptj.modules.data.mybatis.internal.MyBatisRepositoryBindException: " + MESSAGE,
                    new MyBatisRepositoryBindException(MESSAGE).toString());
        }

        @Test
        @DisplayName("it is unchecked, because DS bind methods cannot declare a throws clause")
        void isUnchecked() {
            assertInstanceOf(RuntimeException.class, new MyBatisRepositoryBindException(MESSAGE));
            assertEquals(RuntimeException.class, MyBatisRepositoryBindException.class.getSuperclass());
        }

        @Test
        @DisplayName("it has exactly one, package private, String constructor")
        void hasASinglePackagePrivateConstructor() throws Exception {
            Constructor<?>[] constructors = MyBatisRepositoryBindException.class.getDeclaredConstructors();

            assertEquals(1, constructors.length);
            assertEquals(1, constructors[0].getParameterCount());
            assertEquals(String.class, constructors[0].getParameterTypes()[0]);
            assertFalse(Modifier.isPublic(constructors[0].getModifiers()));
        }

        @Test
        @DisplayName("the class is package private, it is not part of any exported API")
        void isPackagePrivate() {
            int modifiers = MyBatisRepositoryBindException.class.getModifiers();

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
            Field field = MyBatisRepositoryBindException.class.getDeclaredField("serialVersionUID");

            field.setAccessible(true);
            assertEquals(Long.TYPE, field.getType());
            assertTrue(Modifier.isStatic(field.getModifiers()));
            assertTrue(Modifier.isFinal(field.getModifiers()));
            assertEquals(serialVersionUID, field.getLong(null));
        }

        @Test
        @DisplayName("serialVersionUID is the only declared field, so the type carries no extra state")
        void declaresNoState() {
            assertEquals(1, MyBatisRepositoryBindException.class.getDeclaredFields().length);
            assertEquals("serialVersionUID",
                    MyBatisRepositoryBindException.class.getDeclaredFields()[0].getName());
        }

        @Test
        @DisplayName("it declares no methods of its own")
        void declaresNoMethods() {
            assertEquals(0, Arrays.stream(MyBatisRepositoryBindException.class.getDeclaredMethods())
                    .filter(m -> !m.isSynthetic())
                    .count());
        }

        @Test
        @DisplayName("unlike its sibling it declares no @Serial annotation on the field")
        void theFieldCarriesNoAnnotation() throws Exception {
            // @Serial is SOURCE retained, so this can only be checked as "no annotations are recorded on the
            // field"; the JPA counterpart's equivalent field carries one in source.
            Field field = MyBatisRepositoryBindException.class.getDeclaredField("serialVersionUID");

            assertEquals(0, field.getDeclaredAnnotations().length);
        }
    }

    @Nested
    @DisplayName("throwing it")
    class Throwing {

        @Test
        @DisplayName("throwing it from a lambda surfaces the same message")
        void surfacesTheMessage() {
            MyBatisRepositoryBindException thrown = assertThrows(MyBatisRepositoryBindException.class,
                    () -> {
                        throw new MyBatisRepositoryBindException(MESSAGE);
                    });

            assertEquals(MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("it is not a JPA or MyBatis exception, so nothing upstream catches it by type")
        void isNotAFrameworkException() {
            assertFalse(org.apache.ibatis.exceptions.PersistenceException.class
                    .isAssignableFrom(MyBatisRepositoryBindException.class));
            assertFalse(IllegalArgumentException.class.isAssignableFrom(MyBatisRepositoryBindException.class));
        }
    }
}
