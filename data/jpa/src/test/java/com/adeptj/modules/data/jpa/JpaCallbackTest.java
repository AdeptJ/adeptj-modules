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

package com.adeptj.modules.data.jpa;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link JpaCallback} and the neighbouring API shapes it depends on.
 */
@DisplayName("JpaCallback")
class JpaCallbackTest {

    @Nested
    @DisplayName("as a functional interface")
    class FunctionalInterface {

        @Test
        @DisplayName("can be implemented by a lambda that receives the EntityManager")
        void lambdaIsUsable() {
            EntityManager em = mock(EntityManager.class);
            JpaCallback<String> callback = entityManager -> {
                assertSame(em, entityManager);
                return "AdeptJ";
            };

            assertEquals("AdeptJ", callback.doInJpa(em));
        }

        @Test
        @DisplayName("a null return is allowed, the contract says 'or null if none'")
        void nullResultIsAllowed() {
            assertNull(((JpaCallback<Object>) em -> null).doInJpa(mock(EntityManager.class)));
        }

        @Test
        @DisplayName("an unchecked failure from the callback propagates to the caller")
        void failurePropagates() {
            JpaCallback<String> callback = em -> {
                throw new IllegalStateException("callback blew up");
            };

            IllegalStateException thrown =
                    assertThrows(IllegalStateException.class, () -> callback.doInJpa(mock(EntityManager.class)));
            assertEquals("callback blew up", thrown.getMessage());
        }

        @Test
        @DisplayName("declares exactly one abstract method, as @FunctionalInterface requires")
        void hasASingleAbstractMethod() {
            Set<String> abstractMethods = Arrays.stream(JpaCallback.class.getDeclaredMethods())
                    .filter(method -> !method.isSynthetic() && !method.isBridge())
                    .filter(method -> !method.isDefault() && !Modifier.isStatic(method.getModifiers()))
                    .map(Method::getName)
                    .collect(Collectors.toSet());

            assertEquals(Set.of("doInJpa"), abstractMethods);
            assertTrue(JpaCallback.class.isInterface());
            assertNotNull(JpaCallback.class.getAnnotation(java.lang.FunctionalInterface.class));
        }

        @Test
        @DisplayName("the callback receives the EntityManager it is handed and may use it")
        void callbackUsesTheGivenEntityManager() {
            EntityManager em = mock(EntityManager.class);
            JpaCallback<Integer> callback = entityManager -> {
                entityManager.flush();
                return 1;
            };

            assertEquals(1, callback.doInJpa(em));
            verify(em).flush();
        }
    }

    @Nested
    @DisplayName("documented contract")
    class DocumentedContract {

        @Test
        @DisplayName("SUSPECTED BUG: JpaRepository has no executeCallback, so nothing accepts a JpaCallback")
        void documentedEntryPointDoesNotExist() {
            Set<String> repositoryMethods = Arrays.stream(JpaRepository.class.getMethods())
                    .map(Method::getName)
                    .collect(Collectors.toSet());

            assertTrue(repositoryMethods.contains("doWithEntityManager"),
                    "doWithEntityManager is the real callback entry point");
            assertTrue(repositoryMethods.stream().noneMatch(name -> name.contains("Callback")),
                    "JpaCallback's javadoc points at JpaRepository#executeCallback, which does not exist");
        }

        @Test
        @DisplayName("BaseEntity is a pure marker: no methods, no methods inherited from Object either")
        void baseEntityIsAMarker() {
            assertEquals(0, BaseEntity.class.getDeclaredMethods().length);
            assertTrue(BaseEntity.class.isInterface());
            assertInstanceOf(BaseEntity.class, new SampleEntity());
        }

        @Test
        @DisplayName("the one JPA property name the constants class exposes is the exception-handler switch")
        void jpaConstantsPinsTheSystemProperty() {
            assertEquals("enable.eclipselink.exceptionhandler.logging",
                    JpaConstants.SYS_PROP_ENABLE_EXCEPTION_HANDLER_LOGGING);
            assertEquals(1, JpaConstants.class.getDeclaredFields().length);
            assertEquals(1, JpaConstants.class.getDeclaredConstructors().length);
            assertTrue(Modifier.isPrivate(JpaConstants.class.getDeclaredConstructors()[0].getModifiers()));
            assertTrue(Modifier.isFinal(JpaConstants.class.getModifiers()));
        }
    }
}
