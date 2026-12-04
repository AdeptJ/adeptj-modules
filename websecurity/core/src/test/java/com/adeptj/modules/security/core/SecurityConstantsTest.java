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

package com.adeptj.modules.security.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link SecurityConstants}.
 *
 * <p>These values are the wire contract of the security layer: the login form posts
 * {@code j_username}/{@code j_password} to a URI ending in {@code osgi_j_security_check}, the servlet
 * context is registered on {@code /} under the name the Http Whiteboard looks up, and the bearer
 * credential is stashed in the request under {@code .token}. A typo in any of them breaks the login
 * flow silently, so the literal values are asserted here.</p>
 */
@DisplayName("SecurityConstants")
class SecurityConstantsTest {

    @Nested
    @DisplayName("String constants")
    class StringConstants {

        @ParameterizedTest(name = "{0} = \"{1}\"")
        @CsvSource(delimiter = '|', value = {
                "SERVLET_CONTEXT_NAME|AdeptJSecurityHandler",
                "SERVLET_CONTEXT_PATH|/",
                "METHOD_POST|POST",
                "PARAM_J_USERNAME|j_username",
                "PARAM_J_PASSWORD|j_password",
                "LOGIN_URI_SUFFIX|osgi_j_security_check",
                "AUTH_SCHEME_BEARER|Bearer",
                "HEADER_AUTHORIZATION|Authorization",
                "ATTRIBUTE_TOKEN_CREDENTIAL|.token",
                "KEY_REQUEST_ID|REQ_ID"
        })
        void everyConstantIsAPublicStaticFinalWithTheDocumentedValue(String name, String expected)
                throws ReflectiveOperationException {
            Field field = SecurityConstants.class.getDeclaredField(name);
            assertEquals(expected, field.get(null), name);
            assertEquals(String.class, field.getType(), name);
            int modifiers = field.getModifiers();
            assertTrue(Modifier.isPublic(modifiers), name + " must be public");
            assertTrue(Modifier.isStatic(modifiers), name + " must be static");
            assertTrue(Modifier.isFinal(modifiers), name + " must be final");
        }

        @Test
        @DisplayName("the servlet context path is the root, so the handler guards every request")
        void contextPathIsTheRoot() {
            assertEquals("/", SecurityConstants.SERVLET_CONTEXT_PATH);
            assertEquals(1, SecurityConstants.SERVLET_CONTEXT_PATH.length());
        }

        @Test
        @DisplayName("the token attribute name is dotted, which marks it as an implementation private attribute")
        void tokenAttributeNameIsDotted() {
            assertTrue(SecurityConstants.ATTRIBUTE_TOKEN_CREDENTIAL.startsWith("."));
        }

        @Test
        @DisplayName("the bearer scheme is the exact 6 character token without the trailing space")
        void bearerSchemeHasNoTrailingSpace() {
            assertEquals(6, SecurityConstants.AUTH_SCHEME_BEARER.length());
            assertEquals("Bearer", SecurityConstants.AUTH_SCHEME_BEARER);
        }
    }

    @Nested
    @DisplayName("utility class shape")
    class UtilityClassShape {

        @Test
        @DisplayName("is final, declares no public constructor and has no instance state")
        void isANonInstantiableUtilityClass() {
            assertTrue(Modifier.isFinal(SecurityConstants.class.getModifiers()));
            Constructor<?>[] constructors = SecurityConstants.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertTrue(Modifier.isPrivate(constructors[0].getModifiers()));
        }

        @Test
        @DisplayName("declares exactly the ten documented constants and no instance fields")
        void noInstanceState() {
            Field[] fields = SecurityConstants.class.getDeclaredFields();
            assertEquals(10, fields.length);
            for (Field field : fields) {
                assertTrue(Modifier.isStatic(field.getModifiers()), field.getName() + " must be static");
            }
        }
    }
}
