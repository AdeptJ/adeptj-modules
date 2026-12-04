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

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link MyBatisConfig}, the OSGi metatype that drives {@code MyBatisLifecycle}.
 *
 * <p>A metatype's interesting contract is its member set and their defaults, because that is what an
 * administrator gets before touching the console. Defaults are read through {@link Method#getDefaultValue()},
 * which works even though {@code @AttributeDefinition} and {@code @ObjectClassDefinition} are CLASS
 * retained and therefore invisible to reflection at runtime.</p>
 */
@DisplayName("MyBatisConfig")
class MyBatisConfigTest {

    private static Object defaultOf(String member) throws Exception {
        Method method = MyBatisConfig.class.getDeclaredMethod(member);
        return method.getDefaultValue();
    }

    private static Method member(String name) throws Exception {
        return MyBatisConfig.class.getDeclaredMethod(name);
    }

    @Nested
    @DisplayName("annotation shape")
    class Shape {

        @Test
        @DisplayName("it is an annotation type, which is what @Designate(ocd = ...) requires")
        void isAnAnnotationType() {
            assertTrue(MyBatisConfig.class.isAnnotation());
            assertTrue(MyBatisConfig.class.isInterface());
        }

        @Test
        @DisplayName("every member is a zero-argument method, as metatype generation expects")
        void everyMemberIsAMemberMethod() {
            for (Method method : MyBatisConfig.class.getDeclaredMethods()) {
                assertEquals(0, method.getParameterCount(), method.getName());
                assertFalse(Modifier.isStatic(method.getModifiers()), method.getName());
            }
        }

        @Test
        @DisplayName("both members the lifecycle reads exist")
        void declaresEveryMemberTheLifecycleReads() throws Exception {
            assertSame(boolean.class, member("disable_xml_configuration").getReturnType());
            assertSame(String.class, member("environment_id").getReturnType());
        }

        @Test
        @DisplayName("there are exactly two members, nothing else is configurable")
        void declaresExactlyTwoMembers() {
            List<String> names = Arrays.stream(MyBatisConfig.class.getDeclaredMethods())
                    .map(Method::getName)
                    .sorted()
                    .toList();

            assertEquals(List.of("disable_xml_configuration", "environment_id"), names);
        }

        @Test
        @DisplayName("it is not runtime retained, so the annotation is only a build time descriptor")
        void isNotRuntimeRetained() {
            Retention retention = MyBatisConfig.class.getAnnotation(Retention.class);

            // @ObjectClassDefinition declares CLASS retention and does not override it here
            assertTrue(retention == null || retention.value() != RetentionPolicy.RUNTIME,
                    "found " + retention);
            assertNull(MyBatisConfig.class.getAnnotation(
                    org.osgi.service.metatype.annotations.ObjectClassDefinition.class),
                    "CLASS retention means the definition is not readable at runtime");
        }
    }

    @Nested
    @DisplayName("declared defaults")
    class Defaults {

        @Test
        @DisplayName("environment_id defaults to the DEFAULT_ENV_ID constant")
        void environmentIdDefaultsToDevelopment() throws Exception {
            assertEquals("development", defaultOf("environment_id"));
            assertEquals(MyBatisConfig.DEFAULT_ENV_ID, defaultOf("environment_id"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: XML configuration is enabled by default, because the boolean member has no default at all")
        void disableXmlConfigurationHasNoDefault() throws Exception {
            // getDefaultValue() returns null for a member with no default, so the metatype makes the
            // boolean mandatory. Whether that is honoured depends on the metatype renderer, and the
            // attribute is a boolean, which the console would otherwise happily leave unset.
            assertNull(defaultOf("disable_xml_configuration"));
        }

        @Test
        @DisplayName("environment_id is the only member with a default")
        void onlyOneDefaultExists() throws Exception {
            long withDefault = Arrays.stream(MyBatisConfig.class.getDeclaredMethods())
                    .filter(m -> m.getDefaultValue() != null)
                    .count();

            assertEquals(1, withDefault);
        }
    }

    @Nested
    @DisplayName("the DEFAULT_ENV_ID constant")
    class EnvironmentIdConstant {

        @Test
        @DisplayName("its value is the MyBatis conventional environment name")
        void value() throws Exception {
            assertEquals("development", MyBatisConfig.DEFAULT_ENV_ID);
        }

        @Test
        @DisplayName("it is a public static final String, so consumers can refer to it")
        void isAPublicConstant() throws Exception {
            Field field = MyBatisConfig.class.getDeclaredField("DEFAULT_ENV_ID");

            assertSame(String.class, field.getType());
            assertTrue(Modifier.isStatic(field.getModifiers()));
            assertTrue(Modifier.isFinal(field.getModifiers()));
            assertTrue(Modifier.isPublic(field.getModifiers()));
        }

        @Test
        @DisplayName("it is the only field the annotation type declares")
        void isTheOnlyField() {
            assertEquals(1, MyBatisConfig.class.getDeclaredFields().length);
        }
    }
}
