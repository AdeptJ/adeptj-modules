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

import com.adeptj.modules.security.oauth.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_CLIENT_ID;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_CLIENT_SECRET;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_DEBUG_OAUTH2_REQ;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_PROVIDER_NAME;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_REDIRECT_URI;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_SCOPES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for the {@link OAuthProviderConfig} metatype.
 *
 * <p>Every element of the annotation becomes one entry of the ConfigurationAdmin dictionary that
 * {@code OAuthProviderServiceImpl#bindOAuthProviderConfigFactory} reads by {@link Constants} key, where
 * SCR turns the element name's underscores into dots. A renamed element silently turns a configured
 * provider into a missing one, which is what the key mapping tests below protect against.</p>
 */
@DisplayName("OAuthProviderConfig")
class OAuthProviderConfigTest {

    private static final Set<String> CONFIGURATION_KEYS = Set.of(CFG_KEY_PROVIDER_NAME, CFG_KEY_CLIENT_ID,
            CFG_KEY_CLIENT_SECRET, CFG_KEY_REDIRECT_URI, CFG_KEY_SCOPES, CFG_KEY_DEBUG_OAUTH2_REQ);

    /**
     * The name transformation SCR applies: element {@code client_id} is the key {@code client.id}.
     */
    private static String keyOf(String elementName) {
        return elementName.replace('_', '.');
    }

    @Nested
    @DisplayName("element to configuration key mapping")
    class KeyMapping {

        @ParameterizedTest(name = "{0}() feeds the \"{1}\" configuration key")
        @CsvSource(delimiter = '|', value = {
                "provider_name|provider.name",
                "client_id|client.id",
                "client_secret|client.secret",
                "redirect_uri|redirect.uri",
                "scopes|scopes",
                "debug_oauth2_request|debug.oauth2.request"
        })
        void everyElementMapsToADocumentedKey(String element, String expectedKey) throws NoSuchMethodException {
            // the lookup itself is the assertion: SCR must find an element with exactly this name
            OAuthProviderConfig.class.getDeclaredMethod(element);
            assertEquals(expectedKey, keyOf(element), element);
            assertTrue(CONFIGURATION_KEYS.contains(keyOf(element)),
                    element + " has no Constants key, OAuthProviderServiceImpl would never see it");
        }

        @Test
        @DisplayName("no configuration key is without an element, and no element is without a key")
        void mappingIsComplete() {
            Set<String> fromElements = Arrays.stream(OAuthProviderConfig.class.getDeclaredMethods())
                    .map(Method::getName)
                    .filter(name -> !name.startsWith("webconsole"))
                    .map(OAuthProviderConfigTest::keyOf)
                    .collect(Collectors.toSet());
            assertEquals(CONFIGURATION_KEYS, fromElements);
        }

        @Test
        @DisplayName("no configuration key is a prefix of another, so one key can never be read as another")
        void keysAreNotPrefixesOfEachOther() {
            for (String key : CONFIGURATION_KEYS) {
                for (String other : CONFIGURATION_KEYS) {
                    if (!key.equals(other)) {
                        assertFalse(other.startsWith(key + "."), key + " is a prefix of " + other);
                    }
                }
            }
        }
    }

    @Nested
    @DisplayName("element types")
    class ElementTypes {

        @ParameterizedTest(name = "{0}() returns {1}")
        @CsvSource(delimiter = '|', value = {
                "provider_name|java.lang.String",
                "client_id|java.lang.String",
                "client_secret|java.lang.String",
                "redirect_uri|java.lang.String",
                "scopes|[Ljava.lang.String;",
                "debug_oauth2_request|boolean"
        })
        void declaredTypes(String element, String expectedType) throws NoSuchMethodException {
            assertEquals(expectedType,
                    OAuthProviderConfig.class.getDeclaredMethod(element).getReturnType().getName(), element);
        }

        @Test
        @DisplayName("scopes is an array, which is why the binder casts the dictionary value to String[]")
        void scopesIsAnArray() throws NoSuchMethodException {
            assertEquals(String[].class, OAuthProviderConfig.class.getDeclaredMethod("scopes").getReturnType());
        }

        @Test
        @DisplayName("debug_oauth2_request is a primitive boolean, so it can never be read as null")
        void debugIsAPrimitiveBoolean() throws NoSuchMethodException {
            assertEquals(boolean.class,
                    OAuthProviderConfig.class.getDeclaredMethod("debug_oauth2_request").getReturnType());
        }
    }

    @Nested
    @DisplayName("element defaults")
    class Defaults {

        @ParameterizedTest(name = "{0}() has no default, so the configuration is incomplete without it")
        @CsvSource({"provider_name", "client_id", "client_secret", "scopes", "debug_oauth2_request"})
        void mandatoryElementsHaveNoDefault(String element) throws NoSuchMethodException {
            assertNull(OAuthProviderConfig.class.getDeclaredMethod(element).getDefaultValue(), element);
        }

        @Test
        @DisplayName("the redirect uri is the only element with a default")
        void redirectUriHasADefault() throws NoSuchMethodException {
            assertEquals("http://localhost:8080/oauth/callback",
                    OAuthProviderConfig.class.getDeclaredMethod("redirect_uri").getDefaultValue());
        }

        @Test
        @DisplayName("SUSPECTED BUG: the default callback is a plain http URI, an unconfigured one leaks the code")
        void defaultRedirectUriIsInsecureForProduction() throws NoSuchMethodException {
            String fallback = (String) OAuthProviderConfig.class.getDeclaredMethod("redirect_uri")
                    .getDefaultValue();
            assertFalse(fallback.startsWith("https://"),
                    "an OAuth2 authorization code that comes back over plain http can be read by anyone"
                            + " on the path, and an operator who never sets redirect_uri gets this URI");
        }
    }

    @Nested
    @DisplayName("definition shape")
    class DefinitionShape {

        @Test
        @DisplayName("is an annotation type with the six elements plus the WebConsole name hint")
        void isAnAnnotationType() {
            assertTrue(OAuthProviderConfig.class.isAnnotation());
            assertTrue(OAuthProviderConfig.class.isInterface());
            assertEquals(7, OAuthProviderConfig.class.getDeclaredMethods().length);
        }

        @Test
        @DisplayName("every element is a public abstract method with no parameters")
        void elementsAreAbstractMethods() {
            for (Method method : OAuthProviderConfig.class.getDeclaredMethods()) {
                assertTrue(Modifier.isPublic(method.getModifiers()), method.getName());
                assertTrue(Modifier.isAbstract(method.getModifiers()), method.getName());
                assertEquals(0, method.getParameterCount(), method.getName());
            }
        }

        @Test
        @DisplayName("the name hint is what the WebConsole shows for a factory configuration")
        void webConsoleNameHint() throws NoSuchMethodException {
            Method hint = OAuthProviderConfig.class
                    .getDeclaredMethod("webconsole_configurationFactory_nameHint");
            assertEquals("OAuth2 Provider: {" + CFG_KEY_PROVIDER_NAME + "}", hint.getDefaultValue());
        }

        @Test
        @DisplayName("the definition annotation is CLASS retention, bnd writes it out as metatype XML")
        void definitionIsNotRuntimeVisible() {
            assertNull(OAuthProviderConfig.class.getAnnotation(ObjectClassDefinition.class));
            assertEquals(RetentionPolicy.CLASS, ObjectClassDefinition.class.getAnnotation(Retention.class).value());
        }
    }
}
