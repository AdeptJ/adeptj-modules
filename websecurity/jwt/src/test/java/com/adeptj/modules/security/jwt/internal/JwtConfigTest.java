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


package com.adeptj.modules.security.jwt.internal;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JwtConfig}, the metatype definition of the JWT service.
 *
 * <p>The DS and metatype annotations are {@code CLASS} retained, so an applied
 * {@code @AttributeDefinition} cannot be read at runtime. The part of the configuration contract that
 * <em>is</em> observable is the annotation type itself: its members, their types and their declared
 * default values, which is exactly what bnd copies into the generated OCD XML and what ConfigurationAdmin
 * therefore hands to {@link JwtServiceImpl}. Pinning those values is what stops a default drifting into a
 * deployment unnoticed.</p>
 */
@DisplayName("JwtConfig")
class JwtConfigTest {

    private static Object defaultValue(String member) {
        try {
            return JwtConfig.class.getDeclaredMethod(member).getDefaultValue();
        } catch (NoSuchMethodException e) {
            throw new AssertionError("JwtConfig has no member " + member, e);
        }
    }

    private static Set<String> members() {
        return Arrays.stream(JwtConfig.class.getDeclaredMethods())
                .map(Method::getName)
                .collect(Collectors.toSet());
    }

    @Nested
    @DisplayName("the shipped defaults")
    class ShippedDefaults {

        @Test
        @DisplayName("a token is valid for 720 minutes by default, which is a twelve hour bearer token")
        void expirationTimeDefaultsToTwelveHours() {
            assertEquals(720L, defaultValue("expiration_time"));
            assertEquals(720L, JwtConfig.DEFAULT_EXPIRATION_TIME);
            assertEquals(Duration.ofHours(12), Duration.ofMinutes((Long) defaultValue("expiration_time")));
        }

        @Test
        @DisplayName("the constant the default uses is the same one the annotation declares")
        void theDefaultComesFromTheConstant() {
            assertEquals(JwtConfig.DEFAULT_EXPIRATION_TIME, defaultValue("expiration_time"));
        }

        @Test
        @DisplayName("the issuer default is the literal every AdeptJ JWT carries")
        void issuerDefaultsToAdeptJRuntime() {
            assertEquals("AdeptJ Runtime", defaultValue("default_issuer"));
        }

        @Test
        @DisplayName("sub, iss, jti, iat and exp are mandatory out of the box")
        void mandatoryClaimsDefaultToTheFiveRegisteredClaims() {
            Object value = defaultValue("mandatory_claims");

            assertInstanceOfStringArray(value);
            assertArrayEquals(new String[]{Claims.SUBJECT, Claims.ISSUER, Claims.ID, Claims.ISSUED_AT,
                    Claims.EXPIRATION}, (String[]) value);
        }

        @Test
        @DisplayName("the mandatory claim names are the JWT registered claim names, not abbreviations")
        void mandatoryClaimsUseTheWireNames() {
            assertArrayEquals(new String[]{"sub", "iss", "jti", "iat", "exp"}, (String[]) defaultValue(
                    "mandatory_claims"));
        }

        private void assertInstanceOfStringArray(Object value) {
            assertTrue(value instanceof String[], "expected String[], was " + value.getClass());
        }
    }

    @Nested
    @DisplayName("required members")
    class RequiredMembers {

        /**
         * A member without a default value has no usable value if the administrator leaves it out, and
         * {@link JwtServiceImpl} reads all of these during activation.
         */
        @ParameterizedTest(name = "{0} has no default")
        @ValueSource(strings = {"signature_algorithm", "private_key", "private_key_password", "public_key",
                "log_jwt_verification_exception_trace"})
        void theseMembersHaveNoDefault(String member) {
            assertNull(defaultValue(member), member + " must stay without a default: it is key material "
                    + "or a switch nobody should be handed for free");
        }

        @Test
        @DisplayName("every member is either a String, a long, a boolean or a String[]")
        void memberTypes() {
            assertMemberType("signature_algorithm", String.class);
            assertMemberType("private_key", String.class);
            assertMemberType("private_key_password", String.class);
            assertMemberType("public_key", String.class);
            assertMemberType("default_issuer", String.class);
            assertMemberType("expiration_time", long.class);
            assertMemberType("log_jwt_verification_exception_trace", boolean.class);
            assertMemberType("mandatory_claims", String[].class);
        }

        private void assertMemberType(String member, Class<?> type) {
            try {
                assertSame(type, JwtConfig.class.getDeclaredMethod(member).getReturnType(), member);
            } catch (NoSuchMethodException e) {
                throw new AssertionError("JwtConfig has no member " + member, e);
            }
        }

        @Test
        @DisplayName("the configuration surface is exactly the eight members, no silent additions")
        void theMemberSetIsFrozen() {
            assertEquals(Set.of("signature_algorithm", "private_key", "private_key_password", "public_key",
                    "default_issuer", "expiration_time", "log_jwt_verification_exception_trace",
                    "mandatory_claims"), members());
        }
    }

    @Nested
    @DisplayName("as an annotation type")
    class AsAnAnnotation {

        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"ObjectClassDefinition, CLASS", "AttributeDefinition, CLASS"})
        @DisplayName("OSGi metatype annotations are CLASS retained, so reflection cannot see the OCD here")
        void metatypeAnnotationsAreClassRetained(String simpleName, String expected) {
            String name = "org.osgi.service.metatype.annotations." + simpleName;
            Retention retention;
            try {
                retention = Class.forName(name).getAnnotation(Retention.class);
            } catch (ClassNotFoundException e) {
                throw new AssertionError(name + " is not on the test classpath", e);
            }

            assertEquals(RetentionPolicy.valueOf(expected), retention.value(),
                    "bnd reads these at package time; a unit test cannot");
        }

        @Test
        @DisplayName("JwtConfig is an annotation type, so DS treats it as an ObjectClassDefinition")
        void itIsAnAnnotationType() {
            assertTrue(JwtConfig.class.isAnnotation());
            assertTrue(JwtConfig.class.isInterface());
            assertFalse(JwtConfig.class.isAnnotationPresent(Deprecated.class));
        }

        @Test
        @DisplayName("the object class name in the generated OCD is the one administrators see")
        void theObjectClassNameIsNotReadableAtRuntime() {
            assertNull(JwtConfig.class.getAnnotation(ObjectClassDefinition.class),
                    "CLASS retention means the applied annotation is never in the class file's runtime view");
        }
    }
}
