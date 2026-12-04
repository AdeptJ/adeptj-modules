/*
###############################################################################
#                                                                             #
#    Copyright 2016-2024, AdeptJ (http://www.adeptj.com)                      #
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

package com.adeptj.modules.restclient.core;

import com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin;
import com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin.AuthType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.Logger;
import org.slf4j.MDC;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin.AuthType.BASIC;
import static com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin.AuthType.BEARER;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AbstractRestClient}.
 *
 * <p>The transport is a recording stub - {@code doExecute} only remembers the request it was handed -
 * so no socket is ever opened. The logger is a Mockito mock, which is how header injection and plugin
 * binding are verified.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AbstractRestClient")
class AbstractRestClientTest {

    private static final String MDC_ATTR = "AdeptJ-ReqId";

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    private final Logger logger = mock(Logger.class);

    private final TestRestClient client = new TestRestClient(logger);

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private static ClientRequest<String, String> request() {
        return ClientRequest.<String, String>builder().uri(URI_HTTP).build();
    }

    private static AuthorizationHeaderPlugin fullPlugin(AuthType type, String value, String... patterns) {
        AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
        when(plugin.getPathPatterns()).thenReturn(List.of(patterns));
        when(plugin.getType()).thenReturn(type);
        when(plugin.getValue()).thenReturn(value);
        return plugin;
    }

    /**
     * A plugin stub that only knows its patterns; used by the negative cases, where the scheme and the
     * token must never be looked up.
     */
    private static AuthorizationHeaderPlugin patternsOnly(String... patterns) {
        AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
        when(plugin.getPathPatterns()).thenReturn(List.of(patterns));
        return plugin;
    }

    @Nested
    @DisplayName("#get / #post / #put / #patch / #delete")
    class HttpVerbMethods {

        @ParameterizedTest(name = "{0}() defaults to {1}")
        @CsvSource(delimiter = '|', textBlock = """
                'get'    | 'GET'
                'post'   | 'POST'
                'put'    | 'PUT'
                'patch'  | 'PATCH'
                'delete' | 'DELETE'
                """)
        @DisplayName("the verb is applied when the request carries no method")
        void appliesTheVerb(String verb, String expectedMethod) {
            ClientRequest<String, String> request = request();
            assertNull(request.getMethod());

            ClientResponse<String> response = client.dispatch(verb, request);

            assertEquals(HttpMethod.valueOf(expectedMethod), request.getMethod());
            assertSame(request, client.lastRequest);
            assertEquals(1, client.executeCount);
            assertSame(client.cannedResponse, response);
            assertEquals(200, response.getStatus());
        }

        @ParameterizedTest(name = "{0}()")
        @CsvSource(delimiter = '|', textBlock = """
                'get'
                'post'
                'put'
                'patch'
                'delete'
                """)
        @DisplayName("a method that is already set is never overwritten")
        void keepsAnExplicitMethod(String verb) {
            for (HttpMethod method : HttpMethod.values()) {
                TestRestClient client = new TestRestClient(logger);
                ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                        .uri(URI_HTTP)
                        .method(method)
                        .build();
                client.dispatch(verb, request);
                assertSame(method, request.getMethod(), () -> verb + "() must not change " + method);
            }
        }

        @Test
        @DisplayName("get() on a request whose method is HEAD keeps HEAD")
        void getDoesNotForceGet() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.HEAD)
                    .build();
            client.get(request);
            assertSame(HttpMethod.HEAD, request.getMethod());
        }

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("all five typed entry points respect a preset method")
        void typedEntryPoints(HttpMethod preset) {
            TestRestClient client = new TestRestClient(logger);
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(preset)
                    .build();

            client.get(request);
            client.post(request);
            client.put(request);
            client.patch(request);
            client.delete(request);

            assertSame(preset, request.getMethod());
            assertEquals(5, client.executeCount);
        }

        @Test
        @DisplayName("the response of the transport is returned as is")
        void returnsTransportResponse() {
            assertSame(client.cannedResponse, client.get(request()));
        }

        @Test
        @DisplayName("every verb call reaches the transport exactly once")
        void reachesTransportOnce() {
            client.get(request());
            client.post(request());
            client.put(request());
            client.patch(request());
            client.delete(request());
            assertEquals(5, client.executeCount);
        }

        @Test
        @DisplayName("the same request may be sent through several verbs")
        void requestIsReusable() {
            ClientRequest<String, String> request = request();
            client.get(request);
            assertSame(HttpMethod.GET, request.getMethod());
            client.post(request);
            // the method set by get() survives, post() only fills in a null method
            assertSame(HttpMethod.GET, request.getMethod());
            assertEquals(2, client.executeCount);
        }
    }

    @Nested
    @DisplayName("#ensureHttpMethod")
    class EnsureHttpMethod {

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("a null method is replaced by the given one")
        void fillsInNull(HttpMethod fallback) {
            ClientRequest<String, String> request = request();
            client.ensureHttpMethod(request, fallback);
            assertSame(fallback, request.getMethod());
        }

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("an existing method wins over the given one")
        void keepsExisting(HttpMethod existing) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(existing)
                    .build();
            client.ensureHttpMethod(request, HttpMethod.GET);
            assertSame(existing, request.getMethod());
        }

        @Test
        @DisplayName("calling it twice is idempotent")
        void isIdempotent() {
            ClientRequest<String, String> request = request();
            client.ensureHttpMethod(request, HttpMethod.GET);
            client.ensureHttpMethod(request, HttpMethod.POST);
            assertSame(HttpMethod.GET, request.getMethod());
        }

        @Test
        @DisplayName("it does not touch the transport")
        void doesNotExecute() {
            client.ensureHttpMethod(request(), HttpMethod.GET);
            assertEquals(0, client.executeCount);
        }
    }

    @Nested
    @DisplayName("#execute")
    class Execute {

        @Test
        @DisplayName("without any HttpMethod the call is rejected")
        void requiresAMethod() {
            ClientRequest<String, String> request = request();
            RestClientException thrown = assertThrows(RestClientException.class, () -> client.execute(request));
            assertEquals("No HttpMethod set in the ClientRequest!!", thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("a rejected request never reaches the transport")
        void rejectionDoesNotReachTransport() {
            assertThrows(RestClientException.class, () -> client.execute(request()));
            assertEquals(0, client.executeCount);
            assertNull(client.lastRequest);
        }

        @Test
        @DisplayName("the request is left untouched when the call is rejected")
        void requestIsUntouchedOnFailure() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .header("k", "v")
                    .body("payload")
                    .build();
            assertThrows(RestClientException.class, () -> client.execute(request));
            assertNull(request.getMethod());
            assertEquals(Map.of("k", "v"), request.getHeaders());
            assertEquals("payload", request.getBody());
        }

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("any explicit method is accepted, HEAD and OPTIONS included")
        void acceptsAnyMethod(HttpMethod method) {
            TestRestClient client = new TestRestClient(logger);
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .build();
            assertSame(client.cannedResponse, client.execute(request));
            assertSame(request, client.lastRequest);
        }

        @Test
        @DisplayName("a method cleared after building is rejected again")
        void methodCanBeCleared() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            request.setMethod(null);
            assertThrows(RestClientException.class, () -> client.execute(request));
        }

        @Test
        @DisplayName("a client is a RestClient")
        void implementsTheInterface() {
            assertInstanceOf(RestClient.class, client);
        }

        @Test
        @DisplayName("the failure is thrown before the transport, so no logging happens either")
        void failureIsNotLogged() {
            assertThrows(RestClientException.class, () -> client.execute(request()));
            verifyNoInteractions(logger);
        }
    }

    @Nested
    @DisplayName("#getAuthorizationHeaderValue")
    class AuthorizationHeader {

        @Test
        @DisplayName("without any bound plugin there is no header value")
        void noPlugins() {
            assertNull(client.getAuthorizationHeaderValue("/api/users"));
            assertTrue(client.authorizationHeaderPlugins.isEmpty());
            verifyNoInteractions(logger);
        }

        @ParameterizedTest(name = "pattern {0} matches {1}")
        @CsvSource(delimiter = '|', textBlock = """
                '/api/**'    | '/api/users'
                '/api/**'    | '/api/users/1'
                '/api/*'     | '/api/users'
                '/**'        | '/anything'
                '/api/users' | '/api/users'
                '/api/*'     | '/api/'
                """)
        @DisplayName("a matching pattern produces '<scheme> <value>'")
        void matchingPatternBuildsTheHeader(String pattern, String path) {
            TestRestClient client = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(fullPlugin(BEARER, "token-1", pattern));

            assertEquals("Bearer token-1", client.getAuthorizationHeaderValue(path));
        }

        @ParameterizedTest(name = "pattern {0} does not match {1}")
        @CsvSource(delimiter = '|', textBlock = """
                '/api/**'    | '/other/users'
                '/api/*'     | '/api/users/1'
                '/api/users' | '/api/admin'
                '/api/**'    | '/apixyz'
                '/API/**'    | '/api/users'
                """)
        @DisplayName("a non matching pattern yields no value and never asks for the token")
        void nonMatchingPatternIsSilent(String pattern, String path) {
            TestRestClient client = new TestRestClient(logger);
            AuthorizationHeaderPlugin plugin = patternsOnly(pattern);
            client.bindAuthorizationHeaderPlugin(plugin);

            assertNull(client.getAuthorizationHeaderValue(path));
            verify(plugin, never()).getType();
            verify(plugin, never()).getValue();
        }

        @Test
        @DisplayName("Basic and Bearer are rendered with their wire scheme")
        void authTypes() {
            TestRestClient basic = new TestRestClient(logger);
            basic.bindAuthorizationHeaderPlugin(fullPlugin(BASIC, "dXNlcjpwYXNz", "/api/**"));
            assertEquals("Basic dXNlcjpwYXNz", basic.getAuthorizationHeaderValue("/api/users"));

            TestRestClient bearer = new TestRestClient(logger);
            bearer.bindAuthorizationHeaderPlugin(fullPlugin(BEARER, "abc.def", "/api/**"));
            assertEquals("Bearer abc.def", bearer.getAuthorizationHeaderValue("/api/users"));
        }

        @Test
        @DisplayName("the first matching pattern of a plugin wins")
        void firstMatchingPatternWins() {
            TestRestClient client = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(fullPlugin(BEARER, "tok", "/api/**", "/admin/**"));
            assertEquals("Bearer tok", client.getAuthorizationHeaderValue("/api/users"));
        }

        @Test
        @DisplayName("a plugin whose first pattern misses is still tried against its later patterns")
        void laterPatternOfTheSamePluginCanMatch() {
            TestRestClient client = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(fullPlugin(BEARER, "tok", "/other/**", "/api/**"));
            assertEquals("Bearer tok", client.getAuthorizationHeaderValue("/api/users"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a later matching plugin overwrites the earlier one")
        void lastMatchingPluginWins() {
            TestRestClient client = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(fullPlugin(BEARER, "first", "/api/**"));
            client.bindAuthorizationHeaderPlugin(fullPlugin(BASIC, "second", "/api/**"));
            // both plugins match and the loop does not stop at the first hit
            assertEquals("Basic second", client.getAuthorizationHeaderValue("/api/users"));
        }

        @Test
        @DisplayName("a plugin with no patterns contributes nothing")
        void pluginWithoutPatterns() {
            TestRestClient client = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(patternsOnly());
            assertNull(client.getAuthorizationHeaderValue("/api/users"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "/", "/api/users", "http://localhost/api", "/api/../etc"})
        @DisplayName("an unusual request path is matched, never rejected")
        void unusualPaths(String path) {
            TestRestClient client = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(patternsOnly("/api/**"));
            assertDoesNotThrow(() -> client.getAuthorizationHeaderValue(path));
        }

        @Test
        @DisplayName("a match is logged with the request path and the plugin")
        void matchIsLogged() {
            TestRestClient client = new TestRestClient(logger);
            AuthorizationHeaderPlugin plugin = fullPlugin(BEARER, "tok", "/api/**");
            client.bindAuthorizationHeaderPlugin(plugin);

            client.getAuthorizationHeaderValue("/api/users");

            verify(logger).info(contains("Authorization header added to request"), eq("/api/users"), eq(plugin));
        }

        @Test
        @DisplayName("a non match is not logged")
        void nonMatchIsNotLogged() {
            TestRestClient client = new TestRestClient(logger);
            AuthorizationHeaderPlugin plugin = patternsOnly("/api/**");
            client.bindAuthorizationHeaderPlugin(plugin);
            verify(logger).info(eq("Binding AuthorizationHeaderPlugin: {}"), eq(plugin));

            client.getAuthorizationHeaderValue("/other");

            verifyNoMoreInteractions(logger);
        }

        @Test
        @DisplayName("matching is case sensitive, like the default AntPathMatcher")
        void caseSensitivity() {
            TestRestClient client = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(patternsOnly("/api/**"));
            assertNull(client.getAuthorizationHeaderValue("/API/USERS"));
        }

        @Test
        @DisplayName("only the path is considered, a full URL never matches")
        void onlyThePathMatters() {
            TestRestClient client = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(fullPlugin(BEARER, "tok", "/api/**"));
            assertEquals("Bearer tok", client.getAuthorizationHeaderValue("/api/users"));
            assertNull(client.getAuthorizationHeaderValue("http://localhost:8080/api/users"));
        }

        @Test
        @DisplayName("the value is looked up on every call, so a rotating token is picked up")
        void valueIsReadOnEveryCall() {
            TestRestClient client = new TestRestClient(logger);
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            when(plugin.getPathPatterns()).thenReturn(List.of("/api/**"));
            when(plugin.getType()).thenReturn(BEARER);
            when(plugin.getValue()).thenReturn("token-1", "token-2");

            client.bindAuthorizationHeaderPlugin(plugin);

            assertEquals("Bearer token-1", client.getAuthorizationHeaderValue("/api/users"));
            assertEquals("Bearer token-2", client.getAuthorizationHeaderValue("/api/users"));
        }
    }

    @Nested
    @DisplayName("#bindAuthorizationHeaderPlugin / #unbindAuthorizationHeaderPlugin")
    class PluginBinding {

        @Test
        @DisplayName("binding adds the plugin and logs it")
        void bindAdds() {
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            client.bindAuthorizationHeaderPlugin(plugin);

            assertEquals(1, client.authorizationHeaderPlugins.size());
            assertTrue(client.authorizationHeaderPlugins.contains(plugin));
            verify(logger).info(eq("Binding AuthorizationHeaderPlugin: {}"), eq(plugin));
        }

        @Test
        @DisplayName("unbinding removes the plugin and logs it")
        void unbindRemoves() {
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            client.bindAuthorizationHeaderPlugin(plugin);

            client.unbindAuthorizationHeaderPlugin(plugin);

            assertTrue(client.authorizationHeaderPlugins.isEmpty());
            verify(logger).info(eq("Unbind AuthorizationHeaderPlugin: {}"), eq(plugin));
        }

        @Test
        @DisplayName("unbinding a plugin that was never bound is a silent no-op")
        void unbindUnknownIsSilent() {
            client.unbindAuthorizationHeaderPlugin(mock(AuthorizationHeaderPlugin.class));

            assertTrue(client.authorizationHeaderPlugins.isEmpty());
            verifyNoInteractions(logger);
        }

        @Test
        @DisplayName("unbinding twice only logs once")
        void unbindTwiceLogsOnce() {
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            client.bindAuthorizationHeaderPlugin(plugin);

            client.unbindAuthorizationHeaderPlugin(plugin);
            client.unbindAuthorizationHeaderPlugin(plugin);

            verify(logger, times(1)).info(eq("Unbind AuthorizationHeaderPlugin: {}"), eq(plugin));
            verify(logger, times(1)).info(eq("Binding AuthorizationHeaderPlugin: {}"), eq(plugin));
        }

        @Test
        @DisplayName("SUSPECTED BUG: binding the same plugin twice stores it twice")
        void bindTwiceStoresDuplicates() {
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            client.bindAuthorizationHeaderPlugin(plugin);
            client.bindAuthorizationHeaderPlugin(plugin);

            assertEquals(2, client.authorizationHeaderPlugins.size());
        }

        @Test
        @DisplayName("binding and unbinding take effect immediately")
        void bindingTakesEffectImmediately() {
            TestRestClient client = new TestRestClient(logger);
            assertNull(client.getAuthorizationHeaderValue("/api/users"));

            AuthorizationHeaderPlugin plugin = fullPlugin(BEARER, "live", "/api/**");
            client.bindAuthorizationHeaderPlugin(plugin);
            assertEquals("Bearer live", client.getAuthorizationHeaderValue("/api/users"));

            client.unbindAuthorizationHeaderPlugin(plugin);
            assertNull(client.getAuthorizationHeaderValue("/api/users"));
        }

        @Test
        @DisplayName("unbinding one plugin leaves the others in place")
        void unbindKeepsTheOthers() {
            AuthorizationHeaderPlugin first = mock(AuthorizationHeaderPlugin.class);
            AuthorizationHeaderPlugin second = mock(AuthorizationHeaderPlugin.class);
            client.bindAuthorizationHeaderPlugin(first);
            client.bindAuthorizationHeaderPlugin(second);

            client.unbindAuthorizationHeaderPlugin(first);

            assertEquals(1, client.authorizationHeaderPlugins.size());
            assertTrue(client.authorizationHeaderPlugins.contains(second));
        }

        @Test
        @DisplayName("the plugin collection is the OSGi backed list the client itself uses")
        void listIsSharedWithTheLookup() {
            TestRestClient client = new TestRestClient(logger);
            client.authorizationHeaderPlugins.add(fullPlugin(BEARER, "direct", "/api/**"));
            assertEquals("Bearer direct", client.getAuthorizationHeaderValue("/api/users"));
        }
    }

    @Nested
    @DisplayName("#getRequestId")
    class RequestId {

        @Test
        @DisplayName("an existing MDC value is reused and not overwritten")
        void reusesExistingValue() {
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn("upstream-request-id");

                assertEquals("upstream-request-id", client.getRequestId());

                mdc.verify(() -> MDC.put(anyString(), anyString()), never());
            }
        }

        @Test
        @DisplayName("a missing MDC value is filled with a random UUID")
        void generatesAndStoresAnUuid() {
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn(null);

                String reqId = client.getRequestId();

                assertNotNull(reqId);
                assertDoesNotThrow(() -> UUID.fromString(reqId), reqId + " must be a UUID");
                mdc.verify(() -> MDC.put(MDC_ATTR, reqId));
            }
        }

        @Test
        @DisplayName("two calls without MDC support generate two different ids")
        void generatedIdsDiffer() {
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn(null);
                assertNotEquals(client.getRequestId(), client.getRequestId());
            }
        }

        @Test
        @DisplayName("the configured MDC attribute name is used, whatever it is")
        void honoursTheConfiguredAttributeName() {
            TestRestClient other = new TestRestClient(logger, false, "custom.req.id");
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get("custom.req.id")).thenReturn("id-42");
                assertEquals("id-42", other.getRequestId());
                mdc.verify(() -> MDC.get("custom.req.id"));
                mdc.verify(() -> MDC.get(MDC_ATTR), never());
            }
        }

        @Test
        @DisplayName("the generated id is a canonical UUID string")
        void generatedIdIsParsable() {
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn(null);
                String reqId = client.getRequestId();
                assertEquals(reqId, UUID.fromString(reqId).toString());
                assertEquals(36, reqId.length());
            }
        }

        @Test
        @DisplayName("an empty MDC value is kept, it is not treated as missing")
        void emptyValueIsKept() {
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn("");
                assertEquals("", client.getRequestId());
                mdc.verify(() -> MDC.put(anyString(), anyString()), never());
            }
        }
    }

    @Nested
    @DisplayName("constructor state")
    class ConstructorState {

        @Test
        @DisplayName("debugRequest and the MDC attribute name are kept as given")
        void keepsTheConfiguration() {
            assertTrue(client.debugRequest);
            assertEquals(MDC_ATTR, client.mdcReqIdAttrName);

            TestRestClient other = new TestRestClient(logger, false, "other.attr");
            assertFalse(other.debugRequest);
            assertEquals("other.attr", other.mdcReqIdAttrName);
        }

        @Test
        @DisplayName("the plugin list starts out empty and is mutable")
        void startsWithAnEmptyPluginList() {
            TestRestClient other = new TestRestClient(logger);
            assertTrue(other.authorizationHeaderPlugins.isEmpty());
            other.authorizationHeaderPlugins.add(mock(AuthorizationHeaderPlugin.class));
            assertEquals(1, other.authorizationHeaderPlugins.size());
        }

        @Test
        @DisplayName("each client instance has its own plugin list")
        void pluginListsArePerInstance() {
            TestRestClient other = new TestRestClient(logger);
            client.bindAuthorizationHeaderPlugin(mock(AuthorizationHeaderPlugin.class));
            assertEquals(1, client.authorizationHeaderPlugins.size());
            assertEquals(0, other.authorizationHeaderPlugins.size());
        }

        @Test
        @DisplayName("unwrap is left to the concrete client")
        void unwrapIsImplementedByTheSubclass() {
            assertSame(client.internalClient, client.unwrap(Object.class));
        }
    }

    /**
     * A transport stub: it records the request it received and hands back a canned response.
     */
    private static final class TestRestClient extends AbstractRestClient {

        private final Logger logger;

        private final ClientResponse<String> cannedResponse = new ClientResponse<>();

        private final Object internalClient = new Object();

        private ClientRequest<?, ?> lastRequest;

        private int executeCount;

        private TestRestClient(Logger logger) {
            this(logger, true, MDC_ATTR);
        }

        private TestRestClient(Logger logger, boolean debugRequest, String mdcReqIdAttrName) {
            super(debugRequest, mdcReqIdAttrName);
            this.logger = logger;
            this.cannedResponse.setStatus(200);
        }

        @Override
        @SuppressWarnings("unchecked")
        protected <T, R> ClientResponse<R> doExecute(ClientRequest<T, R> request) {
            this.lastRequest = request;
            this.executeCount++;
            return (ClientResponse<R>) this.cannedResponse;
        }

        @Override
        protected Logger getLogger() {
            return this.logger;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <C> C unwrap(Class<C> type) {
            return (C) this.internalClient;
        }

        /**
         * Dispatches to the verb method named by {@code verb} so that the verb tests can be parameterized.
         */
        private ClientResponse<String> dispatch(String verb, ClientRequest<String, String> request) {
            return switch (verb) {
                case "get" -> this.get(request);
                case "post" -> this.post(request);
                case "put" -> this.put(request);
                case "patch" -> this.patch(request);
                case "delete" -> this.delete(request);
                default -> throw new IllegalArgumentException("unknown verb " + verb);
            };
        }
    }
}
