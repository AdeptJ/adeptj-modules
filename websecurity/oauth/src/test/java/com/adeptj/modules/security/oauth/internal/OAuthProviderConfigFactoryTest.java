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

package com.adeptj.modules.security.oauth.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.metatype.annotations.Designate;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link OAuthProviderConfigFactory}.
 *
 * <p>The class is a pure registration anchor: it has no behaviour of its own, its whole job is the
 * {@code @Component} annotation and the factory PID that ConfigurationAdmin and the Felix WebConsole
 * show to the operator. The PID literal is therefore the contract that must not drift.</p>
 */
@DisplayName("OAuthProviderConfigFactory")
class OAuthProviderConfigFactoryTest {

    @Nested
    @DisplayName("the factory PID")
    class FactoryPid {

        @Test
        @DisplayName("is the class name suffixed with .factory, but in the exported package, not the internal one")
        void isTheQualifiedClassName() throws ReflectiveOperationException {
            Field pid = OAuthProviderConfigFactory.class.getDeclaredField("PID");
            String value = (String) pid.get(null);
            assertEquals("com.adeptj.modules.security.oauth.OAuthProviderConfigFactory.factory", value);
            assertTrue(value.endsWith("." + OAuthProviderConfigFactory.class.getSimpleName() + ".factory"));
            assertFalse(value.contains(".internal"),
                    "operators have this pid in their configuration files, deriving it from the "
                            + "implementation package would break every existing configuration");
        }

        @Test
        @DisplayName("is a package private compile time constant String")
        void isAPackagePrivateConstant() throws ReflectiveOperationException {
            Field pid = OAuthProviderConfigFactory.class.getDeclaredField("PID");
            assertTrue(Modifier.isStatic(pid.getModifiers()));
            assertTrue(Modifier.isFinal(pid.getModifiers()));
            assertEquals(String.class, pid.getType());
            assertFalse(Modifier.isPublic(pid.getModifiers()),
                    "the PID is an implementation detail, only the WebConsole needs it");
            assertNotNull(pid.get(null));
        }

        @Test
        @DisplayName("the PID is the only member the class declares apart from its constructor")
        void pidIsTheOnlyState() {
            assertEquals(1, OAuthProviderConfigFactory.class.getDeclaredFields().length);
            assertEquals(0, OAuthProviderConfigFactory.class.getDeclaredMethods().length);
        }
    }

    @Nested
    @DisplayName("component declaration")
    class ComponentDeclaration {

        @Test
        @DisplayName("has the public no-arg constructor SCR needs to instantiate it")
        void publicNoArgConstructor() {
            Constructor<?>[] constructors = OAuthProviderConfigFactory.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertEquals(0, constructors[0].getParameterCount());
            assertTrue(Modifier.isPublic(constructors[0].getModifiers()));
            assertNotNull(new OAuthProviderConfigFactory());
        }

        @Test
        @DisplayName("the Designate and Component annotations are CLASS retention, bnd bakes them into the manifest")
        void annotationsAreNotRuntimeVisible() {
            assertNull(OAuthProviderConfigFactory.class.getAnnotation(Designate.class));
            assertNull(OAuthProviderConfigFactory.class.getAnnotation(Component.class));
            assertEquals(RetentionPolicy.CLASS,
                    Designate.class.getAnnotation(Retention.class).value());
            assertEquals(RetentionPolicy.CLASS,
                    Component.class.getAnnotation(Retention.class).value());
        }

        @Test
        @DisplayName("is a top level public class in the internal package")
        void isATopLevelPublicClass() {
            assertTrue(Modifier.isPublic(OAuthProviderConfigFactory.class.getModifiers()));
            assertNull(OAuthProviderConfigFactory.class.getEnclosingClass());
            assertEquals("com.adeptj.modules.security.oauth.internal",
                    OAuthProviderConfigFactory.class.getPackageName());
        }
    }
}
