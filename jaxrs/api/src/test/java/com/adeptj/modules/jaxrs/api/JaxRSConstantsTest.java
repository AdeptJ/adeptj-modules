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

package com.adeptj.modules.jaxrs.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JaxRSConstants}.
 */
@DisplayName("JaxRSConstants")
class JaxRSConstantsTest {

    @Nested
    @DisplayName("declared constants")
    class Values {

        @Test
        @DisplayName("AUTH_SCHEME_BEARER_WITH_SPACE is the exact HTTP scheme prefix including one space")
        void bearerPrefix() {
            assertEquals("Bearer ", JaxRSConstants.AUTH_SCHEME_BEARER_WITH_SPACE);
            assertEquals(7, JaxRSConstants.AUTH_SCHEME_BEARER_WITH_SPACE.length());
            assertTrue(JaxRSConstants.AUTH_SCHEME_BEARER_WITH_SPACE.endsWith(" "));
        }

        @Test
        @DisplayName("AUTH_SCHEME_TOKEN is the scheme reported by a JWT SecurityContext")
        void tokenScheme() {
            assertEquals("TOKEN", JaxRSConstants.AUTH_SCHEME_TOKEN);
            assertEquals(5, JaxRSConstants.AUTH_SCHEME_TOKEN.length());
        }

        @Test
        @DisplayName("JWT_CLAIM_ROLES is the registered claim name used for authorization")
        void rolesClaim() {
            assertEquals("roles", JaxRSConstants.JWT_CLAIM_ROLES);
            // the claim name is already lower case, so a roles claim key never needs normalizing
            assertEquals(JaxRSConstants.JWT_CLAIM_ROLES, JaxRSConstants.JWT_CLAIM_ROLES.toLowerCase());
        }

        @Test
        @DisplayName("the three constants are mutually distinct")
        void constantsAreDistinct() {
            assertNotEquals(JaxRSConstants.AUTH_SCHEME_BEARER_WITH_SPACE, JaxRSConstants.AUTH_SCHEME_TOKEN);
            assertNotEquals(JaxRSConstants.JWT_CLAIM_ROLES, JaxRSConstants.AUTH_SCHEME_TOKEN);
            assertNotEquals(JaxRSConstants.JWT_CLAIM_ROLES, JaxRSConstants.AUTH_SCHEME_BEARER_WITH_SPACE);
        }
    }

    @Nested
    @DisplayName("type shape")
    class TypeShape {

        @Test
        @DisplayName("is a final class exposing exactly three public static final Strings")
        void isAFinalClassWithOnlyConstants() throws Exception {
            assertTrue(Modifier.isFinal(JaxRSConstants.class.getModifiers()));

            Field[] fields = JaxRSConstants.class.getDeclaredFields();
            assertEquals(3, fields.length);
            for (Field field : fields) {
                assertTrue(Modifier.isPublic(field.getModifiers()), field.getName());
                assertTrue(Modifier.isStatic(field.getModifiers()), field.getName());
                assertTrue(Modifier.isFinal(field.getModifiers()), field.getName());
                assertEquals(String.class, field.getType(), field.getName());
                assertNotNull(field.get(null), field.getName());
            }
        }

        @Test
        @DisplayName("has one, private constructor: it cannot be used as a utility instance")
        void hasASinglePrivateConstructor() throws Exception {
            Constructor<?>[] constructors = JaxRSConstants.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertTrue(Modifier.isPrivate(constructors[0].getModifiers()));

            constructors[0].setAccessible(true);
            assertNotNull(constructors[0].newInstance());
        }
    }
}
