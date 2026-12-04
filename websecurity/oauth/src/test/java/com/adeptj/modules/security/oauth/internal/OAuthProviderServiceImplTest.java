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

import com.adeptj.modules.security.oauth.NoSuchOAuthProviderException;
import com.adeptj.modules.security.oauth.OAuthProvider;
import com.adeptj.modules.security.oauth.OAuthProviderException;
import com.adeptj.modules.security.oauth.OAuthProviderService;
import com.adeptj.modules.security.oauth.OAuthProviderType;
import com.github.scribejava.core.builder.ServiceBuilder;
import com.github.scribejava.core.builder.api.DefaultApi20;
import com.github.scribejava.core.oauth.OAuth20Service;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.MockedConstruction;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_CLIENT_ID;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_CLIENT_SECRET;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_DEBUG_OAUTH2_REQ;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_PROVIDER_NAME;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_REDIRECT_URI;
import static com.adeptj.modules.security.oauth.Constants.CFG_KEY_SCOPES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.osgi.framework.Constants.SERVICE_PID;

/**
 * Tests for {@link OAuthProviderServiceImpl}.
 *
 * <p>The service is the registry the JAX-RS resources look the provider up in. Its inputs are the
 * ConfigurationAdmin dictionaries of the factory configuration, which SCR hands over through the
 * {@code bind}/{@code unbind} callbacks, so the tests hand over the very same {@code Map} shape. The
 * providers themselves are real {@link OAuthProviderImpl} instances; only scribejava's
 * {@code ServiceBuilder} is intercepted, so no socket is ever opened.</p>
 */
@DisplayName("OAuthProviderServiceImpl")
class OAuthProviderServiceImplTest {

    private static final String PID = "com.adeptj.modules.security.oauth.OAuthProviderConfigFactory.factory.1";

    private static final String CLIENT_ID = "test-client-id";

    private static final String CLIENT_SECRET = "test-client-secret";

    private static final String REDIRECT_URI = "http://localhost:8080/oauth/callback";

    private OAuthProviderServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new OAuthProviderServiceImpl();
    }

    /**
     * A ConfigurationAdmin dictionary, built from key/value pairs, exactly as SCR delivers it.
     */
    private static Map<String, Object> properties(Object... keyValuePairs) {
        assertEquals(0, keyValuePairs.length % 2, "key/value pairs expected");
        Map<String, Object> properties = new HashMap<>();
        for (int i = 0; i < keyValuePairs.length; i += 2) {
            properties.put((String) keyValuePairs[i], keyValuePairs[i + 1]);
        }
        return properties;
    }

    private static Map<String, Object> config(String pid, String providerName) {
        return properties(SERVICE_PID, pid, CFG_KEY_PROVIDER_NAME, providerName,
                CFG_KEY_CLIENT_ID, CLIENT_ID, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET,
                CFG_KEY_REDIRECT_URI, REDIRECT_URI, CFG_KEY_SCOPES, new String[]{"email", "profile"},
                CFG_KEY_DEBUG_OAUTH2_REQ, Boolean.FALSE);
    }

    private void bind(Map<String, Object> properties) {
        service.bindOAuthProviderConfigFactory(properties);
    }

    private void unbind(Map<String, Object> properties) {
        service.unbindOAuthProviderConfigFactory(properties);
    }

    private void bindGitHub() {
        bind(config(PID, "github"));
    }

    /**
     * Intercepts the scribejava builder so the wiring a bound provider performs can be observed.
     */
    private MockedConstruction<ServiceBuilder> mockBuilders(OAuth20Service built) {
        return mockConstruction(ServiceBuilder.class, (builder, context) -> {
            lenient().when(builder.apiSecret(anyString())).thenReturn(builder);
            lenient().when(builder.callback(anyString())).thenReturn(builder);
            lenient().when(builder.build(any(DefaultApi20.class))).thenReturn(built);
        });
    }

    @Nested
    @DisplayName("#getProvider(String) on a freshly activated instance")
    class WithoutAnyConfiguration {

        @Test
        @DisplayName("nothing is configured, so asking for a provider says so and names the remedy")
        void nothingIsConfigured() {
            NoSuchOAuthProviderException exception = assertThrows(NoSuchOAuthProviderException.class,
                    () -> service.getProvider("github"));
            assertTrue(exception.getMessage().startsWith("There is no such provider - (github), "
                    + "configured providers are []"), exception.getMessage());
            assertTrue(exception.getMessage().contains("AdeptJ OAuth2 Provider Configurations"),
                    "the operator has to be told where to configure it");
        }

        @Test
        @DisplayName("the failure is unchecked and an OAuthProviderException")
        void failureIsAnUncheckedOAuthProviderException() {
            assertThrows(OAuthProviderException.class, () -> service.getProvider("google"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null provider name dies on the map instead of naming the missing provider")
        void nullProviderNameIsNotHandled() {
            assertThrows(NullPointerException.class, () -> service.getProvider(null));
        }

        @Test
        @DisplayName("an unknown name never matches, whatever the case")
        void lookupIsExact() {
            assertThrows(NoSuchOAuthProviderException.class, () -> service.getProvider("GitHub"));
            assertThrows(NoSuchOAuthProviderException.class, () -> service.getProvider("github "));
        }
    }

    @Nested
    @DisplayName("OSGi bindOAuthProviderConfigFactory(Map)")
    class Binding {

        @Test
        @DisplayName("a complete configuration registers the provider under its name")
        void registersTheProvider() {
            bindGitHub();
            OAuthProvider provider = service.getProvider("github");
            assertNotNull(provider);
            assertSame(OAuthProviderType.GITHUB, provider.getProviderType());
        }

        @Test
        @DisplayName("the same provider instance is handed out every time, the registry is not rebuilt")
        void handsOutTheSameInstance() {
            bindGitHub();
            assertSame(service.getProvider("github"), service.getProvider("github"));
        }

        @Test
        @DisplayName("the configured values reach the provider: the callback gains the provider suffix")
        void configuredValuesReachTheProvider() {
            bind(properties(SERVICE_PID, PID, CFG_KEY_PROVIDER_NAME, "github",
                    CFG_KEY_CLIENT_ID, CLIENT_ID, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET,
                    CFG_KEY_REDIRECT_URI, REDIRECT_URI));
            assertEquals("OAuthProvider [name=github, redirectUri=" + REDIRECT_URI + "/github]",
                    service.getProvider("github").toString());
        }

        @Test
        @DisplayName("the metatype default callback is used as it comes from ConfigurationAdmin")
        void defaultRedirectUriFromTheMetatype() {
            String metatypeDefault = "http://localhost:8080/oauth/callback";
            bind(properties(SERVICE_PID, PID, CFG_KEY_PROVIDER_NAME, "google",
                    CFG_KEY_CLIENT_ID, CLIENT_ID, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET,
                    CFG_KEY_REDIRECT_URI, metatypeDefault, CFG_KEY_SCOPES, new String[0],
                    CFG_KEY_DEBUG_OAUTH2_REQ, Boolean.FALSE));
            assertTrue(service.getProvider("google").toString().contains(metatypeDefault + "/google"));
        }

        @Test
        @DisplayName("several providers are registered side by side and named in the failure message")
        void severalProviders() {
            bind(config(PID, "github"));
            bind(config(PID + ".2", "google"));
            assertSame(OAuthProviderType.GITHUB, service.getProvider("github").getProviderType());
            assertSame(OAuthProviderType.GOOGLE, service.getProvider("google").getProviderType());

            NoSuchOAuthProviderException exception = assertThrows(NoSuchOAuthProviderException.class,
                    () -> service.getProvider("facebook"));
            assertTrue(exception.getMessage().contains("github"), exception.getMessage());
            assertTrue(exception.getMessage().contains("google"), exception.getMessage());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a second provider with the same name is refused, the first one silently wins")
        void duplicateProviderNameIsIgnored() {
            bind(config(PID, "github"));
            bind(properties(SERVICE_PID, PID + ".2", CFG_KEY_PROVIDER_NAME, "github",
                    CFG_KEY_CLIENT_ID, "another-id", CFG_KEY_CLIENT_SECRET, "another-secret",
                    CFG_KEY_REDIRECT_URI, "http://otherhost/cb"));

            OAuthProvider provider = service.getProvider("github");
            assertTrue(provider.toString().contains(REDIRECT_URI + "/github"),
                    "the first configuration must still be the live one");
            assertFalse(provider.toString().contains("otherhost"), provider.toString());
        }

        @Test
        @DisplayName("a duplicate configuration leaves no pid behind, so unbinding it removes nothing")
        void duplicatePidIsNotTracked() {
            bind(config(PID, "github"));
            Map<String, Object> duplicate = config(PID + ".2", "github");
            bind(duplicate);

            unbind(duplicate);
            assertNotNull(service.getProvider("github"), "the duplicate pid was never registered");

            unbind(config(PID, "github"));
            assertThrows(NoSuchOAuthProviderException.class, () -> service.getProvider("github"));
        }

        @ParameterizedTest(name = "provider name \"{0}\" is refused with: {1}")
        @CsvSource(delimiter = '|', value = {
                "gitlab|Unknown provider(gitlab)",
                "GitHub|Unknown provider(GitHub)",
                "GITLAB|Unknown provider(GITLAB)"
        })
        @DisplayName("an unknown provider name fails the binding, nothing is registered")
        void unknownProviderNameFailsBinding(String providerName, String expectedMessage) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> bind(config(PID, providerName)));
            assertEquals(expectedMessage, exception.getMessage());
            assertThrows(NoSuchOAuthProviderException.class, () -> service.getProvider(providerName));
        }

        @ParameterizedTest(name = "client id \"{0}\" fails the binding")
        @NullAndEmptySource
        @DisplayName("a missing or empty client id fails the binding with the clientId message")
        void invalidClientIdFailsBinding(String clientId) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> bind(properties(SERVICE_PID, PID, CFG_KEY_PROVIDER_NAME, "github",
                            CFG_KEY_CLIENT_ID, clientId, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET,
                            CFG_KEY_REDIRECT_URI, REDIRECT_URI)));
            assertEquals("clientId can't be null!", exception.getMessage());
            assertThrows(NoSuchOAuthProviderException.class, () -> service.getProvider("github"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a configuration without provider.name dies with a bare NullPointerException")
        void missingProviderNameIsANullPointerException() {
            assertThrows(NullPointerException.class, () -> bind(properties(SERVICE_PID, PID,
                    CFG_KEY_CLIENT_ID, CLIENT_ID, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET,
                    CFG_KEY_REDIRECT_URI, REDIRECT_URI)));
        }

        @Test
        @DisplayName("a missing redirect uri is refused, the metatype default is not applied by the binder")
        void missingRedirectUriIsRefused() {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> bind(properties(SERVICE_PID, PID, CFG_KEY_PROVIDER_NAME, "github",
                            CFG_KEY_CLIENT_ID, CLIENT_ID, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET)));
            assertEquals("redirectUri can't be null!", exception.getMessage());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a scopes value that is not a String[] dies with a ClassCastException")
        void scopesMustBeAStringArray() {
            assertThrows(ClassCastException.class, () -> bind(properties(SERVICE_PID, PID,
                    CFG_KEY_PROVIDER_NAME, "github", CFG_KEY_CLIENT_ID, CLIENT_ID,
                    CFG_KEY_CLIENT_SECRET, CLIENT_SECRET, CFG_KEY_REDIRECT_URI, REDIRECT_URI,
                    CFG_KEY_SCOPES, "email,profile")));
        }

        @Test
        @DisplayName("the scopes and the debug flag from the dictionary are handed to the provider")
        void scopesAndDebugAreHandedToTheProvider() {
            OAuth20Service built = mock(OAuth20Service.class);
            bind(properties(SERVICE_PID, PID, CFG_KEY_PROVIDER_NAME, "github",
                    CFG_KEY_CLIENT_ID, CLIENT_ID, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET,
                    CFG_KEY_REDIRECT_URI, REDIRECT_URI, CFG_KEY_SCOPES, new String[]{"email", "profile"},
                    CFG_KEY_DEBUG_OAUTH2_REQ, Boolean.TRUE));
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders(built)) {
                service.getProvider("github").getAuthorizationUrl();
                ServiceBuilder builder = mocked.constructed().get(0);
                verify(builder).apiSecret(CLIENT_SECRET);
                verify(builder).callback(REDIRECT_URI + "/github");
                verify(builder).defaultScope("email profile");
                verify(builder).debug();
            }
        }

        @Test
        @DisplayName("SUSPECTED BUG: a debug flag that is not a Boolean is read as false")
        void onlyABooleanEnablesDebug() {
            OAuth20Service built = mock(OAuth20Service.class);
            bind(properties(SERVICE_PID, PID, CFG_KEY_PROVIDER_NAME, "github",
                    CFG_KEY_CLIENT_ID, CLIENT_ID, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET,
                    CFG_KEY_REDIRECT_URI, REDIRECT_URI, CFG_KEY_SCOPES, new String[0],
                    CFG_KEY_DEBUG_OAUTH2_REQ, "true"));
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders(built)) {
                service.getProvider("github").getAuthorizationUrl();
                verify(mocked.constructed().get(0), never()).debug();
            }
        }

        @Test
        @DisplayName("no scopes at all means no default scope is sent to the provider")
        void noScopesNoDefaultScope() {
            OAuth20Service built = mock(OAuth20Service.class);
            bind(properties(SERVICE_PID, PID, CFG_KEY_PROVIDER_NAME, "github",
                    CFG_KEY_CLIENT_ID, CLIENT_ID, CFG_KEY_CLIENT_SECRET, CLIENT_SECRET,
                    CFG_KEY_REDIRECT_URI, REDIRECT_URI));
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders(built)) {
                service.getProvider("github").getAuthorizationUrl();
                verify(mocked.constructed().get(0), never()).defaultScope(anyString());
            }
        }

        @Test
        @DisplayName("a configuration update, unbind then bind, replaces the provider")
        void configUpdateRebinds() {
            bindGitHub();
            OAuthProvider before = service.getProvider("github");

            unbind(config(PID, "github"));
            bind(config(PID, "github"));

            OAuthProvider after = service.getProvider("github");
            assertNotNull(after);
            assertNotSame(before, after, "a rebind must not hand out the retired provider");
        }
    }

    @Nested
    @DisplayName("OSGi unbindOAuthProviderConfigFactory(Map)")
    class Unbinding {

        @Test
        @DisplayName("the very same dictionary removes the provider again")
        void removesTheProvider() {
            Map<String, Object> configuration = config(PID, "github");
            bind(configuration);

            unbind(configuration);

            assertThrows(NoSuchOAuthProviderException.class, () -> service.getProvider("github"));
        }

        @Test
        @DisplayName("only the unbound provider goes, the others stay")
        void onlyTheUnboundProviderGoes() {
            Map<String, Object> github = config(PID, "github");
            bind(github);
            bind(config(PID + ".2", "google"));

            unbind(github);

            assertThrows(NoSuchOAuthProviderException.class, () -> service.getProvider("github"));
            assertSame(OAuthProviderType.GOOGLE, service.getProvider("google").getProviderType());
        }

        @Test
        @DisplayName("SUSPECTED BUG: an unbind with an unknown pid leaves the provider registered forever")
        void unknownPidRemovesNothing() {
            bindGitHub();
            unbind(config("some.other.pid", "github"));
            assertNotNull(service.getProvider("github"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a pid whose provider name differs orphans the provider, it can never be removed")
        void mismatchedProviderNameOrphansTheProvider() {
            bindGitHub();

            // SCR hands over the dictionary of the retiring configuration; when the provider name in it
            // does not match the one that was registered under this pid, the pid is dropped but the
            // provider stays in the map, unreachable for any later unbind.
            unbind(config(PID, "google"));
            assertNotNull(service.getProvider("github"), "the provider is still registered");

            unbind(config(PID, "github"));
            assertNotNull(service.getProvider("github"), "and it can never be unbound again");
        }

        @Test
        @DisplayName("unbinding what was never bound is not an error")
        void unbindOfNothingIsHarmless() {
            unbind(config(PID, "github"));
            assertThrows(NoSuchOAuthProviderException.class, () -> service.getProvider("github"));
        }

        @Test
        @DisplayName("unbinding everything leaves the registry empty again")
        void emptyAgain() {
            Map<String, Object> github = config(PID, "github");
            Map<String, Object> google = config(PID + ".2", "google");
            bind(github);
            bind(google);

            unbind(github);
            unbind(google);

            NoSuchOAuthProviderException exception = assertThrows(NoSuchOAuthProviderException.class,
                    () -> service.getProvider("github"));
            assertTrue(exception.getMessage().contains("configured providers are []"), exception.getMessage());
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("implements the published OAuthProviderService")
        void implementsTheService() {
            assertTrue(OAuthProviderService.class.isAssignableFrom(OAuthProviderServiceImpl.class));
        }

        @Test
        @DisplayName("has the public no-arg constructor SCR needs")
        void publicNoArgConstructor() {
            Constructor<?>[] constructors = OAuthProviderServiceImpl.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertEquals(0, constructors[0].getParameterCount());
            assertTrue(Modifier.isPublic(constructors[0].getModifiers()));
        }

        @Test
        @DisplayName("the bind and unbind callbacks are protected and take the dictionary")
        void callbacksAreProtected() throws NoSuchMethodException {
            Method bind = OAuthProviderServiceImpl.class.getDeclaredMethod(
                    "bindOAuthProviderConfigFactory", Map.class);
            Method unbind = OAuthProviderServiceImpl.class.getDeclaredMethod(
                    "unbindOAuthProviderConfigFactory", Map.class);
            assertTrue(Modifier.isProtected(bind.getModifiers()), "SCR injects a configuration reference");
            assertTrue(Modifier.isProtected(unbind.getModifiers()));
        }

        @Test
        @DisplayName("holds the registry in instance state, so two instances never share providers")
        void stateIsPerInstance() {
            OAuthProviderServiceImpl other = new OAuthProviderServiceImpl();
            bindGitHub();
            assertNotNull(service.getProvider("github"));
            assertThrows(NoSuchOAuthProviderException.class, () -> other.getProvider("github"));
        }

        @Test
        @DisplayName("the registry and the pid list are the only instance fields")
        void instanceFields() {
            int instanceFields = 0;
            for (Field field : OAuthProviderServiceImpl.class.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    instanceFields++;
                    assertTrue(Modifier.isPrivate(field.getModifiers()) && Modifier.isFinal(field.getModifiers()),
                            field.getName());
                }
            }
            assertEquals(2, instanceFields);
        }

        @Test
        @DisplayName("the @ProviderType marker is CLASS retention, bnd records it in the manifest")
        void providerTypeIsNotRuntimeVisible() {
            assertNull(OAuthProviderServiceImpl.class
                    .getAnnotation(org.osgi.annotation.versioning.ProviderType.class));
            assertEquals(RetentionPolicy.CLASS, org.osgi.annotation.versioning.ProviderType.class
                    .getAnnotation(Retention.class).value());
        }
    }
}
