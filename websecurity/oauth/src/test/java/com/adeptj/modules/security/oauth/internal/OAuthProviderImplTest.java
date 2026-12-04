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

import com.adeptj.modules.security.oauth.OAuthAccessToken;
import com.adeptj.modules.security.oauth.OAuthProviderException;
import com.adeptj.modules.security.oauth.OAuthProviderType;
import com.github.scribejava.apis.FacebookApi;
import com.github.scribejava.apis.GitHubApi;
import com.github.scribejava.apis.GoogleApi20;
import com.github.scribejava.apis.LinkedInApi20;
import com.github.scribejava.core.builder.ServiceBuilder;
import com.github.scribejava.core.builder.api.DefaultApi20;
import com.github.scribejava.core.model.OAuth2AccessToken;
import com.github.scribejava.core.oauth.OAuth20Service;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link OAuthProviderImpl}.
 *
 * <p>The provider builds a scribejava {@code OAuth20Service} on every call, and that service is the
 * only thing in this module that talks to the network. {@code mockConstruction} replaces the
 * {@link ServiceBuilder} the provider news up and hands back a mocked {@link OAuth20Service}, so the
 * wiring of client id, secret, callback, scope and debug becomes observable without a socket, and the
 * exception translation of all four entry points can be pinned down.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OAuthProviderImpl")
class OAuthProviderImplTest {

    private static final String CLIENT_ID = "test-client-id";

    private static final String CLIENT_SECRET = "test-client-secret";

    private static final String REDIRECT_URI = "http://localhost:8080/oauth/callback";

    private static final String AUTHORIZATION_URL = "https://github.com/login/oauth/authorize?client_id=x";

    private static final String CODE = "1994706e6de7fa97a93d";

    /**
     * The mocked scribejava service every built builder hands back.
     */
    @Mock
    private OAuth20Service service;

    /**
     * The constructor argument of every {@link ServiceBuilder} the provider created.
     */
    private List<Object> builderConstructorArgs;

    private OAuthProviderImpl provider(String providerName) {
        return new OAuthProviderImpl(providerName, CLIENT_ID, CLIENT_SECRET, REDIRECT_URI);
    }

    private MockedConstruction<ServiceBuilder> mockBuilders() {
        builderConstructorArgs = new ArrayList<>(2);
        return mockConstruction(ServiceBuilder.class, (builder, context) -> {
            builderConstructorArgs.add(context.arguments().get(0));
            lenient().when(builder.apiSecret(anyString())).thenReturn(builder);
            lenient().when(builder.callback(anyString())).thenReturn(builder);
            lenient().when(builder.build(any(DefaultApi20.class))).thenReturn(service);
        });
    }

    private ServiceBuilder builderAt(MockedConstruction<ServiceBuilder> mocked, int index) {
        assertTrue(mocked.constructed().size() > index, "expected at least " + (index + 1) + " builder(s)");
        return mocked.constructed().get(index);
    }

    private DefaultApi20 builtApi(ServiceBuilder builder) {
        ArgumentCaptor<DefaultApi20> api = ArgumentCaptor.forClass(DefaultApi20.class);
        verify(builder).build(api.capture());
        return api.getValue();
    }

    /**
     * The scopes matrix: {@code null} means {@code setScope} is never called at all.
     */
    private static String[] scopes(String token) {
        if ("none".equals(token)) {
            return null;
        }
        if ("empty".equals(token)) {
            return new String[0];
        }
        return token.split(";;", -1);
    }

    @Nested
    @DisplayName("#OAuthProviderImpl(String, String, String, String)")
    class Construction {

        @ParameterizedTest(name = "\"{0}\" becomes {1} and the callback gains the \"/{2}\" suffix")
        @CsvSource(delimiter = '|', value = {
                "github|GITHUB|github",
                "google|GOOGLE|google",
                "facebook|FACEBOOK|facebook",
                "linkedin|LINKEDIN|linkedin"
        })
        void everyKnownProviderIsAccepted(String providerName, OAuthProviderType expected, String suffix) {
            OAuthProviderImpl provider = provider(providerName);
            assertSame(expected, provider.getProviderType());
            assertEquals("OAuthProvider [name=" + suffix + ", redirectUri=" + REDIRECT_URI + "/" + suffix + "]",
                    provider.toString());
        }

        @ParameterizedTest(name = "unknown provider \"{0}\" is rejected at construction")
        @ValueSource(strings = {"gitlab", "GitHub", "GITHub", "GOOGLE", "git-hub", "github2", "provider"})
        @DisplayName("SUSPECTED BUG: the provider name must be exact, so \"GitHub\" is a hard failure")
        void unknownProviderNamesAreRejected(String providerName) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> provider(providerName));
            assertEquals("Unknown provider(" + providerName + ")", exception.getMessage());
        }

        @Test
        @DisplayName("a null provider name is rejected with the provider message, not a NullPointerException")
        void nullProviderName() {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> new OAuthProviderImpl(null, CLIENT_ID, CLIENT_SECRET, REDIRECT_URI));
            assertEquals("Unknown provider(null)", exception.getMessage());
        }

        @ParameterizedTest(name = "provider={0} id=\"{1}\" secret=\"{2}\" uri=\"{3}\" -> {4}")
        @CsvSource(delimiter = '|', value = {
                // provider | client id | client secret | redirect uri | expected message
                "github||s3cr3t|http://host/cb|clientId can't be null!",
                "github|id||http://host/cb|clientSecret can't be null!",
                "github|id|s3cr3t||redirectUri can't be null!"
        })
        @DisplayName("an empty client id, client secret or redirect uri is refused with its own message")
        void blankCredentialsAreRefused(String provider, String clientId, String clientSecret,
                                        String redirectUri, String expectedMessage) {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> new OAuthProviderImpl(provider, clientId, clientSecret, redirectUri));
            assertEquals(expectedMessage, exception.getMessage());
        }

        @ParameterizedTest(name = "a whitespace only client id/secret/uri passes validation: [{0}]")
        @ValueSource(strings = {" ", "\t", "  "})
        @DisplayName("SUSPECTED BUG: StringUtils.isNotEmpty accepts a blank credential")
        void whitespaceCredentialsPassValidation(String blank) {
            OAuthProviderImpl provider = new OAuthProviderImpl("github", blank, blank, blank);
            assertSame(OAuthProviderType.GITHUB, provider.getProviderType());
            assertNotNull(provider.toString());
        }

        @Test
        @DisplayName("the provider name is validated before the credentials")
        void providerNameIsValidatedFirst() {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> new OAuthProviderImpl("gitlab", "", "", ""));
            assertEquals("Unknown provider(gitlab)", exception.getMessage());
        }

        @Test
        @DisplayName("the client id is validated before the client secret and the redirect uri")
        void credentialsAreValidatedInOrder() {
            assertEquals("clientId can't be null!", assertThrows(IllegalArgumentException.class,
                    () -> new OAuthProviderImpl("github", "", "", "")).getMessage());
            assertEquals("clientSecret can't be null!", assertThrows(IllegalArgumentException.class,
                    () -> new OAuthProviderImpl("github", CLIENT_ID, "", "")).getMessage());
        }

        @Test
        @DisplayName("SUSPECTED BUG: the configured redirect uri is concatenated blindly, so a trailing slash doubles up")
        void trailingSlashIsNotNormalised() {
            OAuthProviderImpl provider = new OAuthProviderImpl("github", CLIENT_ID, CLIENT_SECRET,
                    REDIRECT_URI + "/");
            assertTrue(provider.toString().contains("/oauth/callback//github"), provider.toString());
        }

        @Test
        @DisplayName("the provider type and the redirect uri survive every call, there is no lazy state")
        void typeIsStable() {
            OAuthProviderImpl provider = provider("github");
            assertSame(provider.getProviderType(), provider.getProviderType());
            assertEquals(provider.toString(), provider.toString());
        }
    }

    @Nested
    @DisplayName("#getAuthorizationUrl()")
    class AuthorizationUrl {

        @Test
        @DisplayName("returns what the scribejava service says and closes the service")
        void returnsTheServiceAnswer() throws IOException {
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            OAuthProviderImpl provider = provider("github");
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                assertEquals(AUTHORIZATION_URL, provider.getAuthorizationUrl());
                verify(service).getAuthorizationUrl();
            }
            verify(service).close();
        }

        @Test
        @DisplayName("the builder gets the client id, the secret and the provider suffixed callback")
        void wiresTheClientCredentials() {
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            OAuthProviderImpl provider = provider("github");
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                ServiceBuilder builder = builderAt(mocked, 0);
                verify(builder).apiSecret(CLIENT_SECRET);
                verify(builder).callback(REDIRECT_URI + "/github");
                assertSame(GitHubApi.instance(), builtApi(builder));
            }
            assertEquals(List.of(CLIENT_ID), builderConstructorArgs);
        }

        @ParameterizedTest(name = "{0} builds {1} with token endpoint {2}")
        @CsvSource(delimiter = '|', value = {
                "github|GitHubApi|https://github.com/login/oauth/access_token",
                "google|GoogleApi20|https://oauth2.googleapis.com/token",
                "facebook|FacebookApi|https://graph.facebook.com/v3.2/oauth/access_token",
                "linkedin|LinkedInApi20|https://www.linkedin.com/oauth/v2/accessToken"
        })
        void everyProviderBuildsItsOwnApi(String providerName, String apiSimpleName, String tokenEndpoint) {
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            OAuthProviderImpl provider = provider(providerName);
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                DefaultApi20 api = builtApi(builderAt(mocked, 0));
                assertEquals(apiSimpleName, api.getClass().getSimpleName());
                assertEquals(tokenEndpoint, api.getAccessTokenEndpoint());
            }
        }

        @ParameterizedTest(name = "scopes {0} -> defaultScope {1}")
        @CsvSource(delimiter = '|', value = {
                "none|SKIPPED",
                "empty|SKIPPED",
                "email|email",
                "email;;profile|email profile",
                "openid;;email;;profile|openid email profile",
                "a;;b;;c;;d|a b c d"
        })
        void scopesAreJoinedWithASingleSpace(String scopeToken, String expectedScope) {
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            OAuthProviderImpl provider = provider("github");
            String[] configured = scopes(scopeToken);
            if (configured != null) {
                provider.setScope(configured);
            }
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                ServiceBuilder builder = builderAt(mocked, 0);
                if ("SKIPPED".equals(expectedScope)) {
                    verify(builder, never()).defaultScope(anyString());
                } else {
                    verify(builder).defaultScope(expectedScope);
                }
            }
        }

        @ParameterizedTest(name = "debug_oauth2_request={0} -> debug() is {1}")
        @CsvSource(delimiter = '|', value = {"true|CALLED", "false|SKIPPED"})
        void debugIsOnlyEnabledWhenConfigured(boolean debug, String expected) {
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            OAuthProviderImpl provider = provider("github");
            provider.setDebug(debug);
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                ServiceBuilder builder = builderAt(mocked, 0);
                if ("CALLED".equals(expected)) {
                    verify(builder).debug();
                } else {
                    verify(builder, never()).debug();
                }
            }
        }

        @Test
        @DisplayName("the wiring order is secret, callback, scope, debug, then build")
        void wiringOrder() {
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            OAuthProviderImpl provider = provider("google");
            provider.setScope(new String[]{"email"});
            provider.setDebug(true);
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                ServiceBuilder builder = builderAt(mocked, 0);
                InOrder inOrder = Mockito.inOrder(builder);
                inOrder.verify(builder).apiSecret(CLIENT_SECRET);
                inOrder.verify(builder).callback(REDIRECT_URI + "/google");
                inOrder.verify(builder).defaultScope("email");
                inOrder.verify(builder).debug();
                inOrder.verify(builder).build(any(DefaultApi20.class));
            }
        }

        @Test
        @DisplayName("a new service is built for every call, nothing is cached, so setScope applies at once")
        void serviceIsBuiltPerCall() throws IOException {
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            OAuthProviderImpl provider = provider("github");
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                provider.setScope(new String[]{"email", "profile"});
                provider.getAuthorizationUrl();

                verify(service, times(2)).getAuthorizationUrl();
                verify(builderAt(mocked, 0), never()).defaultScope(anyString());
                verify(builderAt(mocked, 1)).defaultScope("email profile");
            }
            verify(service, times(2)).close();
        }

        @Test
        @DisplayName("SUSPECTED BUG: an IOException is only possible from close(), so a failed close loses the url")
        void closeFailureLosesTheUrl() throws IOException {
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            doThrow(new IOException("close of the http client failed")).when(service).close();
            OAuthProviderImpl provider = provider("github");
            OAuthProviderException exception;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                exception = assertThrows(OAuthProviderException.class, provider::getAuthorizationUrl);
            }
            assertEquals("close of the http client failed", exception.getMessage());
            assertInstanceOf(IOException.class, exception.getCause());
        }

        @Test
        @DisplayName("SUSPECTED BUG: only IOException is translated, a runtime failure reaches JAX-RS untranslated")
        void runtimeFailuresAreNotTranslated() throws IOException {
            when(service.getAuthorizationUrl()).thenThrow(new IllegalStateException("no authorization url"));
            OAuthProviderImpl provider = provider("github");
            IllegalStateException exception;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                exception = assertThrows(IllegalStateException.class, provider::getAuthorizationUrl);
            }
            assertEquals("no authorization url", exception.getMessage());
            // the service is still closed on the way out
            verify(service).close();
        }
    }

    @Nested
    @DisplayName("#getAccessToken(String)")
    class AccessToken {

        private OAuthProviderImpl provider = provider("github");

        private OAuth2AccessToken scribeToken() {
            return new OAuth2AccessToken("gho_access", "bearer", 3600, "ghr_refresh", "read:user user:email",
                    "access_token=gho_access");
        }

        @Test
        @DisplayName("every field of the scribejava token is copied into the module token")
        void copiesEveryField() throws Exception {
            when(service.getAccessToken(CODE)).thenReturn(scribeToken());
            OAuthAccessToken token;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                token = provider.getAccessToken(CODE);
            }
            assertEquals("gho_access", token.getAccessToken());
            assertEquals("bearer", token.getTokenType());
            assertEquals(3600, token.getExpiresIn().intValue());
            assertEquals("ghr_refresh", token.getRefreshToken());
            assertEquals("read:user user:email", token.getScope());
        }

        @Test
        @DisplayName("the authorization code is handed over unchanged and the service is closed")
        void passesTheCodeThrough() throws Exception {
            when(service.getAccessToken(CODE)).thenReturn(scribeToken());
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                assertNotNull(provider("linkedin").getAccessToken(CODE));
                verify(service).getAccessToken(CODE);
            }
            verify(service).close();
        }

        @Test
        @DisplayName("an IOException from the token endpoint is translated, message and cause kept")
        void translatesIoException() throws Exception {
            IOException cause = new IOException("Connection reset");
            when(service.getAccessToken(CODE)).thenThrow(cause);
            OAuthProviderException exception;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                exception = assertThrows(OAuthProviderException.class, () -> provider.getAccessToken(CODE));
            }
            assertEquals("Connection reset", exception.getMessage());
            assertSame(cause, exception.getCause());
        }

        @Test
        @DisplayName("an InterruptedException is translated like the other checked failures, message and cause kept")
        void translatesInterruptedException() throws Exception {
            InterruptedException cause = new InterruptedException("thread interrupted while waiting");
            when(service.getAccessToken(CODE)).thenThrow(cause);
            OAuthProviderException exception;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                exception = assertThrows(OAuthProviderException.class, () -> provider.getAccessToken(CODE));
            }
            assertSame(cause, exception.getCause());
            // OAuthProviderException(ex.getMessage(), ex): what the caller sees is exactly what the
            // InterruptedException carried, which is null for an interrupt that was never labelled.
            assertEquals("thread interrupted while waiting", exception.getMessage());
        }

        @Test
        @DisplayName("an ExecutionException is translated like any other checked failure")
        void translatesExecutionException() throws Exception {
            ExecutionException cause = new ExecutionException("exchange failed", new IOException("404"));
            when(service.getAccessToken(CODE)).thenThrow(cause);
            OAuthProviderException exception;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                exception = assertThrows(OAuthProviderException.class, () -> provider.getAccessToken(CODE));
            }
            assertEquals("exchange failed", exception.getMessage());
            assertSame(cause, exception.getCause());
            assertInstanceOf(IOException.class, exception.getCause().getCause());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null token turns into an OAuth failure whose root cause is a raw NPE")
        void nullTokenBecomesANestedNullPointerException() throws Exception {
            when(service.getAccessToken(CODE)).thenReturn(null);
            OAuthProviderException exception;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                exception = assertThrows(OAuthProviderException.class, () -> provider.getAccessToken(CODE));
            }
            assertInstanceOf(NullPointerException.class, exception.getCause());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a token obtained successfully is thrown away when close() fails")
        void closeFailureThrowsTheTokenAway() throws Exception {
            when(service.getAccessToken(CODE)).thenReturn(scribeToken());
            doThrow(new IOException("close failed")).when(service).close();
            OAuthProviderException exception;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                exception = assertThrows(OAuthProviderException.class, () -> provider.getAccessToken(CODE));
            }
            assertEquals("close failed", exception.getMessage());
            verify(service).getAccessToken(CODE);
        }

        @Test
        @DisplayName("SUSPECTED BUG: an InterruptedException is wrapped without restoring the interrupt")
        void interruptFlagIsNotRestored() throws Exception {
            when(service.getAccessToken(CODE)).thenThrow(new InterruptedException());
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                assertThrows(OAuthProviderException.class, () -> provider.getAccessToken(CODE));
            }
            assertFalse(Thread.currentThread().isInterrupted(),
                    "documented behaviour: the interrupt is swallowed, so the calling thread is left"
                            + " with a clear interrupt flag and the pool cannot notice anything is wrong");
        }

        @Test
        @DisplayName("a service that reports a token without expiry keeps the null expiry")
        void missingExpiryIsKept() throws Exception {
            when(service.getAccessToken(CODE)).thenReturn(new OAuth2AccessToken("at", "bearer", null,
                    null, null, "access_token=at"));
            OAuthAccessToken token;
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                token = provider.getAccessToken(CODE);
            }
            assertEquals("at", token.getAccessToken());
            assertNull(token.getExpiresIn());
            assertNull(token.getRefreshToken());
            assertNull(token.getScope());
        }
    }

    @Nested
    @DisplayName("#doWithOAuthService(Consumer) and #doWithOAuthService(Function)")
    class WithService {

        private final OAuthProviderImpl provider = provider("github");

        @Test
        @DisplayName("the consumer gets the freshly built service and the service is closed afterwards")
        void consumerGetsTheBuiltService() throws IOException {
            List<OAuth20Service> seen = new ArrayList<>(1);
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.doWithOAuthService((Consumer<OAuth20Service>) seen::add);
                verify(service).close();
            }
            assertEquals(1, seen.size());
            assertSame(service, seen.get(0));
        }

        @Test
        @DisplayName("the function's value is returned verbatim and the service is closed afterwards")
        void functionValueIsReturned() throws IOException {
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                String value = provider.doWithOAuthService((Function<OAuth20Service, String>)
                        service -> "token-type:" + service.getDefaultScope());
                assertEquals("token-type:null", value);
            }
            verify(service).close();
        }

        @Test
        @DisplayName("a consumer failure is translated into an OAuthProviderException")
        void consumerFailureIsTranslated() {
            IllegalStateException cause = new IllegalStateException("profile lookup failed");
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                OAuthProviderException exception = assertThrows(OAuthProviderException.class,
                        () -> provider.doWithOAuthService((Consumer<OAuth20Service>) service -> {
                            throw cause;
                        }));
                assertEquals("profile lookup failed", exception.getMessage());
                assertSame(cause, exception.getCause());
            }
        }

        @Test
        @DisplayName("a function failure is translated into an OAuthProviderException")
        void functionFailureIsTranslated() {
            IOException cause = new IOException("cannot write the token");
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                OAuthProviderException exception = assertThrows(OAuthProviderException.class,
                        () -> provider.doWithOAuthService((Function<OAuth20Service, String>) service -> {
                            throw new UncheckedIOException(cause);
                        }));
                assertSame(cause, exception.getCause().getCause());
            }
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null consumer is reported as an OAuth failure, not as a contract error")
        void nullConsumerIsTranslated() {
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                OAuthProviderException exception = assertThrows(OAuthProviderException.class,
                        () -> provider.doWithOAuthService((Consumer<OAuth20Service>) null));
                assertInstanceOf(NullPointerException.class, exception.getCause());
            }
        }

        @Test
        @DisplayName("the service is closed even when the callback fails")
        void serviceIsClosedWhenTheCallbackFails() throws IOException {
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                assertThrows(OAuthProviderException.class,
                        () -> provider.doWithOAuthService((Function<OAuth20Service, String>) service -> {
                            throw new IllegalStateException("nope");
                        }));
            }
            verify(service).close();
        }

        @Test
        @DisplayName("SUSPECTED BUG: a close failure after a successful callback hides a good outcome")
        void closeFailureHidesASuccessfulCallback() throws IOException {
            doThrow(new IOException("close failed")).when(service).close();
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                OAuthProviderException exception = assertThrows(OAuthProviderException.class,
                        () -> provider.doWithOAuthService((Function<OAuth20Service, String>) service -> "ok"));
                assertEquals("close failed", exception.getMessage());
            }
        }

        @Test
        @DisplayName("each of the two overloads builds exactly one service")
        void oneServicePerCall() throws IOException {
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.doWithOAuthService((Consumer<OAuth20Service>) service -> {
                });
                provider.doWithOAuthService((Function<OAuth20Service, Integer>) service -> 42);
                assertEquals(2, mocked.constructed().size());
            }
            verify(service, times(2)).close();
        }
    }

    @Nested
    @DisplayName("state and logging")
    class StateAndLogging {

        @Test
        @DisplayName("toString keeps the client secret out, and every other detail too")
        void toStringLeaksNoSecret() {
            OAuthProviderImpl provider = new OAuthProviderImpl("github", CLIENT_ID, CLIENT_SECRET, REDIRECT_URI);
            String printed = provider.toString();
            assertFalse(printed.contains(CLIENT_SECRET), printed);
            assertFalse(printed.contains(CLIENT_ID), printed);
            assertTrue(printed.contains("github"), printed);
        }

        @Test
        @DisplayName("setScope(null) and setScope(new String[0]) leave the provider without a scope")
        void emptyScopesAreIgnored() {
            OAuthProviderImpl provider = provider("github");
            provider.setScope(null);
            provider.setScope(new String[0]);
            provider.setDebug(false);
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                ServiceBuilder builder = builderAt(mocked, 0);
                verify(builder, never()).defaultScope(anyString());
                verify(builder, never()).debug();
            }
        }

        @Test
        @DisplayName("the last setScope wins, scopes are not accumulated")
        void lastSetScopeWins() {
            OAuthProviderImpl provider = provider("github");
            provider.setScope(new String[]{"first"});
            provider.setScope(new String[]{"second", "third"});
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                verify(builderAt(mocked, 0)).defaultScope("second third");
            }
        }

        @Test
        @DisplayName("a single element scope array is passed without a trailing separator")
        void singleScopeHasNoSeparator() {
            OAuthProviderImpl provider = provider("github");
            provider.setScope(new String[]{"repo"});
            when(service.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL);
            try (MockedConstruction<ServiceBuilder> mocked = mockBuilders()) {
                provider.getAuthorizationUrl();
                verify(builderAt(mocked, 0)).defaultScope("repo");
            }
        }

        @Test
        @DisplayName("the package private setters are the only way to change the state after activation")
        void settersArePackagePrivateAndReturnVoid() throws NoSuchMethodException {
            assertEquals(void.class, OAuthProviderImpl.class.getDeclaredMethod("setScope", String[].class)
                    .getReturnType());
            assertEquals(void.class, OAuthProviderImpl.class.getDeclaredMethod("setDebug", boolean.class)
                    .getReturnType());
            assertFalse(Modifier.isPublic(
                    OAuthProviderImpl.class.getDeclaredMethod("setScope", String[].class).getModifiers()));
        }
    }
}
