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

package com.adeptj.modules.restclient.jetty.internal;

import com.adeptj.modules.restclient.core.AbstractRestClient;
import com.adeptj.modules.restclient.core.ClientRequest;
import com.adeptj.modules.restclient.core.ClientResponse;
import com.adeptj.modules.restclient.core.HttpMethod;
import com.adeptj.modules.restclient.core.RestClient;
import com.adeptj.modules.restclient.core.RestClientException;
import com.adeptj.modules.restclient.core.RestClientInitializationException;
import com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin;
import com.adeptj.modules.restclient.jetty.util.JettyRequestFactory;
import org.eclipse.jetty.client.ContentResponse;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.Request;
import org.eclipse.jetty.client.transport.HttpClientTransportOverHTTP;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.io.ClientConnector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.Logger;
import org.slf4j.MDC;

import java.lang.reflect.Field;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin.AuthType.BASIC;
import static com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin.AuthType.BEARER;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JettyRestClient}.
 *
 * <p>Nothing is ever sent and no Jetty thread is ever started: every {@link HttpClient} construction is
 * intercepted, so the client the component builds in its {@code @Activate} method is a mock whose
 * transport is a mocked {@link HttpClientTransportOverHTTP} over a mocked {@link ClientConnector}. The
 * per-request {@link Request} is a mock as well, and the header consumers are replayed against real
 * {@link HttpFields.Mutable} to see what was really added.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("JettyRestClient")
class JettyRestClientTest {

    private static final String MDC_ATTR = "JETTY_HTTP_CLIENT_REQ_ID";

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    private final ClientConnector connector = mock(ClientConnector.class);

    private final HttpClientTransportOverHTTP transport = mock(HttpClientTransportOverHTTP.class);

    private final Request jettyRequest = mock(Request.class, RETURNS_SELF);

    private RuntimeException startFailure;

    private boolean stubTransport = true;

    JettyRestClientTest() {
        when(this.transport.getClientConnector()).thenReturn(this.connector);
        when(this.jettyRequest.getPath()).thenReturn("/api/users");
        // A real Jetty request always has a header field, the debug logger iterates over it.
        when(this.jettyRequest.getHeaders()).thenReturn(HttpFields.EMPTY);
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    // ------------------------------- scaffolding -------------------------------

    private JettyRestClient.JettyHttpClientConfig config() {
        JettyRestClient.JettyHttpClientConfig config = mock(JettyRestClient.JettyHttpClientConfig.class);
        when(config.name()).thenReturn("AdeptJ Test Client");
        when(config.connect_timeout()).thenReturn(15_000L);
        when(config.idle_timeout()).thenReturn(30_000L);
        when(config.max_connections_per_destination()).thenReturn(6);
        when(config.max_requests_queued_per_destination()).thenReturn(128);
        when(config.request_buffer_size()).thenReturn(2_048);
        when(config.response_buffer_size()).thenReturn(4_096);
        when(config.max_redirects()).thenReturn(4);
        when(config.address_resolution_timeout()).thenReturn(5_000L);
        when(config.tcp_no_delay()).thenReturn(true);
        when(config.follow_redirects()).thenReturn(true);
        when(config.debug_request()).thenReturn(false);
        when(config.mdc_req_id_attribute_name()).thenReturn(MDC_ATTR);
        return config;
    }

    /**
     * Builds a client whose Jetty {@link HttpClient} is a mock, so that activation never touches the
     * network and never starts a thread pool.
     */
    private JettyRestClient givenClient(JettyRestClient.JettyHttpClientConfig config) {
        try (MockedConstruction<HttpClient> ignored = mockConstruction(HttpClient.class, (mock, context) -> {
            if (JettyRestClientTest.this.stubTransport) {
                doReturn(JettyRestClientTest.this.transport).when(mock).getHttpClientTransport();
            }
            if (JettyRestClientTest.this.startFailure != null) {
                doThrow(JettyRestClientTest.this.startFailure).when(mock).start();
            }
        })) {
            return new JettyRestClient(config);
        }
    }

    /**
     * The mocked Jetty client the constructor created, reached through the public {@code unwrap} API.
     */
    private HttpClient jettyClientOf(JettyRestClient client) {
        HttpClient httpClient = client.unwrap(HttpClient.class);
        assertNotNull(httpClient, "the constructor must have created the Jetty client");
        when(httpClient.newRequest(any(URI.class))).thenReturn(this.jettyRequest);
        return httpClient;
    }

    private ContentResponse contentResponse(int status, String reason, HttpFields headers, String body) {
        ContentResponse response = mock(ContentResponse.class);
        when(response.getStatus()).thenReturn(status);
        when(response.getReason()).thenReturn(reason);
        when(response.getHeaders()).thenReturn(headers);
        when(response.getContent()).thenReturn(body == null ? null : body.getBytes(StandardCharsets.UTF_8));
        when(response.getContentAsString()).thenReturn(body);
        return response;
    }

    private ContentResponse successful(String body) throws Exception {
        ContentResponse response = contentResponse(200, "OK", HttpFields.EMPTY, body);
        when(this.jettyRequest.send()).thenReturn(response);
        return response;
    }

    /**
     * Replays every header consumer the request received on a real {@link HttpFields.Mutable}.
     */
    @SuppressWarnings("unchecked")
    private HttpFields headersAppliedByRequest() {
        ArgumentCaptor<Consumer<HttpFields.Mutable>> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(this.jettyRequest, atLeastOnce()).headers(captor.capture());
        HttpFields.Mutable fields = HttpFields.build();
        // The factory registers one consumer, an Authorization plugin may register a second one.
        captor.getAllValues().forEach(consumer -> consumer.accept(fields));
        return fields;
    }

    private static List<AuthorizationHeaderPlugin> pluginsOf(JettyRestClient client) throws Exception {
        Field field = AbstractRestClient.class.getDeclaredField("authorizationHeaderPlugins");
        field.setAccessible(true);
        return (List<AuthorizationHeaderPlugin>) field.get(client);
    }

    private static AuthorizationHeaderPlugin plugin(AuthorizationHeaderPlugin.AuthType type, String value,
                                                    String... patterns) {
        AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
        when(plugin.getPathPatterns()).thenReturn(List.of(patterns));
        when(plugin.getType()).thenReturn(type);
        when(plugin.getValue()).thenReturn(value);
        return plugin;
    }

    // ------------------------------- tests -------------------------------

    @Nested
    @DisplayName("#JettyRestClient(JettyHttpClientConfig) - activate")
    class Activate {

        @Test
        @DisplayName("every timeout, buffer and limit of the configuration reaches the Jetty client")
        void configurationIsApplied() {
            JettyRestClient client = givenClient(config());
            HttpClient httpClient = client.unwrap(HttpClient.class);
            verify(httpClient).setFollowRedirects(true);
            verify(httpClient).setName("AdeptJ Test Client");
            verify(httpClient).setConnectTimeout(15_000L);
            verify(httpClient).setIdleTimeout(30_000L);
            verify(httpClient).setMaxConnectionsPerDestination(6);
            verify(httpClient).setMaxRequestsQueuedPerDestination(128);
            verify(httpClient).setAddressResolutionTimeout(5_000L);
            verify(httpClient).setMaxRedirects(4);
            verify(httpClient).setRequestBufferSize(2_048);
            verify(httpClient).setResponseBufferSize(4_096);
        }

        @Test
        @DisplayName("the values are taken from the configuration, not from the annotation defaults")
        void valuesComeFromTheConfiguration() {
            JettyRestClient.JettyHttpClientConfig config = config();
            when(config.name()).thenReturn("Totally Different");
            when(config.connect_timeout()).thenReturn(1L);
            when(config.idle_timeout()).thenReturn(2L);
            when(config.max_connections_per_destination()).thenReturn(3);
            when(config.max_requests_queued_per_destination()).thenReturn(5);
            when(config.request_buffer_size()).thenReturn(7);
            when(config.response_buffer_size()).thenReturn(11);
            when(config.max_redirects()).thenReturn(13);
            when(config.address_resolution_timeout()).thenReturn(17L);
            when(config.follow_redirects()).thenReturn(false);
            JettyRestClient client = givenClient(config);
            HttpClient httpClient = client.unwrap(HttpClient.class);
            verify(httpClient).setName("Totally Different");
            verify(httpClient).setConnectTimeout(1L);
            verify(httpClient).setIdleTimeout(2L);
            verify(httpClient).setMaxConnectionsPerDestination(3);
            verify(httpClient).setMaxRequestsQueuedPerDestination(5);
            verify(httpClient).setRequestBufferSize(7);
            verify(httpClient).setResponseBufferSize(11);
            verify(httpClient).setMaxRedirects(13);
            verify(httpClient).setAddressResolutionTimeout(17L);
            verify(httpClient).setFollowRedirects(false);
        }

        @ParameterizedTest(name = "tcp_no_delay = {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("TCP no delay is set on the client connector of the transport")
        void tcpNoDelay(boolean tcpNoDelay) {
            JettyRestClient.JettyHttpClientConfig config = config();
            when(config.tcp_no_delay()).thenReturn(tcpNoDelay);
            givenClient(config);
            verify(JettyRestClientTest.this.connector).setTCPNoDelay(tcpNoDelay);
        }

        @Test
        @DisplayName("the Jetty client is started exactly once")
        void startedOnce() throws Exception {
            JettyRestClient client = givenClient(config());
            verify(client.unwrap(HttpClient.class)).start();
        }

        @Test
        @DisplayName("the transport is looked up once, and only its connector is touched")
        void transportIsUsedOnce() throws Exception {
            JettyRestClient client = givenClient(config());
            verify(client.unwrap(HttpClient.class)).getHttpClientTransport();
            verify(JettyRestClientTest.this.transport).getClientConnector();
        }

        @Test
        @DisplayName("a client that fails to start fails the activation, with the cause kept")
        void startFailure() {
            JettyRestClientTest.this.startFailure = new IllegalStateException("cannot bind");
            RestClientInitializationException thrown = assertThrows(RestClientInitializationException.class,
                    () -> givenClient(config()));
            assertSame(JettyRestClientTest.this.startFailure, thrown.getCause());
        }

        @Test
        @DisplayName("a missing transport makes the activation fail instead of producing a broken client")
        void missingTransport() {
            JettyRestClientTest.this.stubTransport = false;
            RestClientInitializationException thrown = assertThrows(RestClientInitializationException.class,
                    () -> givenClient(config()));
            assertInstanceOf(NullPointerException.class, thrown.getCause());
        }

        @Test
        @DisplayName("debug_request does not change activation")
        void debugDoesNotChangeActivation() throws Exception {
            JettyRestClient.JettyHttpClientConfig config = config();
            when(config.debug_request()).thenReturn(true);
            JettyRestClient client = givenClient(config);
            verify(client.unwrap(HttpClient.class)).start();
        }

        @Test
        @DisplayName("the component is a RestClient")
        void implementsRestClient() {
            assertInstanceOf(RestClient.class, givenClient(config()));
        }

        @Test
        @DisplayName("no configuration attribute is read more than once")
        void configurationIsReadOnceEach() {
            JettyRestClient.JettyHttpClientConfig config = config();
            givenClient(config);
            verify(config, times(1)).name();
            verify(config, times(1)).connect_timeout();
            verify(config, times(1)).idle_timeout();
            verify(config, times(1)).max_connections_per_destination();
            verify(config, times(1)).max_requests_queued_per_destination();
            verify(config, times(1)).request_buffer_size();
            verify(config, times(1)).response_buffer_size();
            verify(config, times(1)).max_redirects();
            verify(config, times(1)).address_resolution_timeout();
            verify(config, times(1)).tcp_no_delay();
            verify(config, times(1)).follow_redirects();
            verify(config, times(1)).debug_request();
            verify(config, times(1)).mdc_req_id_attribute_name();
        }
    }

    @Nested
    @DisplayName("configuration contract")
    class Configuration {

        @ParameterizedTest(name = "{0} defaults to {1}")
        @CsvSource(delimiter = '|', textBlock = """
                'name'                             | 'AdeptJ Jetty HttpClient'
                'connect_timeout'                  | '60000'
                'idle_timeout'                     | '60000'
                'max_connections_per_destination'  | '64'
                'max_requests_queued_per_destination' | '1024'
                'request_buffer_size'              | '4096'
                'response_buffer_size'             | '16384'
                'max_redirects'                    | '8'
                'address_resolution_timeout'       | '15000'
                'tcp_no_delay'                     | 'true'
                'follow_redirects'                 | 'true'
                'mdc_req_id_attribute_name'        | 'JETTY_HTTP_CLIENT_REQ_ID'
                """)
        @DisplayName("every attribute but debug_request has a default")
        void defaults(String attribute, String expectedDefault) throws Exception {
            Object defaultValue = JettyRestClient.JettyHttpClientConfig.class
                    .getDeclaredMethod(attribute).getDefaultValue();
            assertNotNull(defaultValue, attribute + " must have a default");
            assertEquals(expectedDefault, String.valueOf(defaultValue));
        }

        @Test
        @DisplayName("debug_request has no default, so it must be configured explicitly")
        void debugRequestHasNoDefault() throws Exception {
            assertNull(JettyRestClient.JettyHttpClientConfig.class.getDeclaredMethod("debug_request")
                    .getDefaultValue());
        }

        @Test
        @DisplayName("the config is an annotation interface with one accessor per attribute")
        void isAnAnnotation() {
            assertTrue(JettyRestClient.JettyHttpClientConfig.class.isAnnotation());
            // The metatype annotations have CLASS retention, so bnd - not reflection - reads them.
            assertEquals(13, java.util.Arrays.stream(JettyRestClient.JettyHttpClientConfig.class
                    .getDeclaredMethods()).filter(m -> m.getParameterCount() == 0).count());
        }
    }

    @Nested
    @DisplayName("#doExecute")
    class DoExecute {

        @Test
        @DisplayName("the Jetty response is mapped into a ClientResponse for the caller")
        void mapsTheResponse() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("{\"name\":\"AdeptJ\"}");
            ClientResponse<String> mapped = client.get(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .build());
            assertEquals(200, mapped.getStatus());
            assertEquals("OK", mapped.getReason());
            assertEquals("{\"name\":\"AdeptJ\"}", mapped.getContent());
        }

        @ParameterizedTest(name = "{0}() -> {1}")
        @CsvSource(delimiter = '|', textBlock = """
                'get'    | 'GET'
                'post'   | 'POST'
                'put'    | 'PUT'
                'patch'  | 'PATCH'
                'delete' | 'DELETE'
                """)
        @DisplayName("every verb helper sets that verb and sends once")
        void verbHelpers(String verb, String expectedMethod) throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("body");
            ClientRequest<String, String> request = ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .build();
            switch (verb) {
                case "get" -> client.get(request);
                case "post" -> client.post(request);
                case "put" -> client.put(request);
                case "patch" -> client.patch(request);
                default -> client.delete(request);
            }
            verify(JettyRestClientTest.this.jettyRequest).method(expectedMethod);
            verify(JettyRestClientTest.this.jettyRequest, times(1)).send();
        }

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("execute keeps the verb that the ClientRequest carries")
        void executeKeepsTheVerb(HttpMethod method) throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("body");
            client.execute(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .method(method)
                    .build());
            verify(JettyRestClientTest.this.jettyRequest).method(method.name());
        }

        @Test
        @DisplayName("the request is built by JettyRequestFactory over the very client that was created")
        void requestComesFromTheClient() throws Exception {
            JettyRestClient client = givenClient(config());
            HttpClient httpClient = jettyClientOf(client);
            successful("body");
            ClientResponse<String> mapped = client.get(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .build());
            verify(httpClient).newRequest(URI_HTTP);
            assertNotNull(mapped);
        }

        @Test
        @DisplayName("a request without a method never reaches Jetty")
        void noMethod() throws Exception {
            JettyRestClient client = givenClient(config());
            HttpClient httpClient = jettyClientOf(client);
            RestClientException thrown = assertThrows(RestClientException.class,
                    () -> client.execute(ClientRequest.<String, String>builder().uri(URI_HTTP).build()));
            assertEquals("No HttpMethod set in the ClientRequest!!", thrown.getMessage());
            verify(httpClient, never()).newRequest(any(URI.class));
        }

        @Test
        @DisplayName("the whole request - timeout, headers, params and body - is handed to Jetty")
        void fullRequest() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("created");
            client.post(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .timeout(1_234L)
                    .header("X-Tenant", "acme")
                    .queryParam("notify", "true")
                    .body("{\"a\":1}")
                    .build());
            verify(JettyRestClientTest.this.jettyRequest).timeout(1_234L, TimeUnit.MILLISECONDS);
            verify(JettyRestClientTest.this.jettyRequest).param("notify", "true");
            verify(JettyRestClientTest.this.jettyRequest).body(any(Request.Content.class));
            assertEquals("acme", headersAppliedByRequest().get("X-Tenant"));
        }

        @Test
        @DisplayName("response headers are copied into the ClientResponse")
        void responseHeaders() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            ContentResponse response = contentResponse(201, "Created",
                    HttpFields.build().add("X-Trace", "t1"), "created-body");
            when(JettyRestClientTest.this.jettyRequest.send()).thenReturn(response);
            ClientResponse<String> mapped = client.get(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .build());
            assertEquals(201, mapped.getStatus());
            assertEquals("created-body", mapped.getContent());
            assertEquals("t1", mapped.getHeaders().get("X-Trace"));
        }

        @Test
        @DisplayName("a byte[] response type returns the raw bytes")
        void byteResponse() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("raw-bytes");
            ClientResponse<byte[]> mapped = client.get(ClientRequest.<String, byte[]>builder(byte[].class)
                    .uri(URI_HTTP)
                    .build());
            assertEquals("raw-bytes", new String(mapped.getContent(), StandardCharsets.UTF_8));
        }

        @Test
        @DisplayName("without a response type the body is left alone")
        void noResponseType() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            ContentResponse response = successful("body");
            ClientResponse<Object> mapped = client.get(ClientRequest.<String, Object>builder()
                    .uri(URI_HTTP)
                    .build());
            assertNull(mapped.getContent());
            verify(response, never()).getContent();
        }

        @Test
        @DisplayName("a failure while sending is wrapped in a RestClientException with the cause kept")
        void sendFailure() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            ExecutionException cause = new ExecutionException(new java.io.IOException("connection reset"));
            when(JettyRestClientTest.this.jettyRequest.send()).thenThrow(cause);
            RestClientException thrown = assertThrows(RestClientException.class,
                    () -> client.get(ClientRequest.<String, String>builder(String.class)
                            .uri(URI_HTTP).build()));
            assertSame(cause, thrown.getCause());
        }

        @Test
        @DisplayName("a timeout while sending is wrapped the same way")
        void timeoutFailure() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            java.util.concurrent.TimeoutException cause = new java.util.concurrent.TimeoutException("30000 ms");
            when(JettyRestClientTest.this.jettyRequest.send()).thenThrow(cause);
            RestClientException thrown = assertThrows(RestClientException.class,
                    () -> client.get(ClientRequest.<String, String>builder(String.class)
                            .uri(URI_HTTP).build()));
            assertSame(cause, thrown.getCause());
        }

        @Test
        @DisplayName("a response that cannot be mapped is wrapped too, it never escapes raw")
        void mappingFailure() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            ContentResponse response = contentResponse(200, "OK", HttpFields.EMPTY, "not json");
            when(JettyRestClientTest.this.jettyRequest.send()).thenReturn(response);
            RestClientException thrown = assertThrows(RestClientException.class,
                    () -> client.get(ClientRequest.<String, Payload>builder(Payload.class)
                            .uri(URI_HTTP).build()));
            assertInstanceOf(com.adeptj.modules.restclient.core.JacksonException.class, thrown.getCause());
        }

        @Test
        @DisplayName("a URI that cannot be turned into a Jetty request is wrapped as well")
        void requestBuildFailure() throws Exception {
            JettyRestClient client = givenClient(config());
            HttpClient httpClient = client.unwrap(HttpClient.class);
            when(httpClient.newRequest(any(URI.class))).thenThrow(new IllegalArgumentException("bad uri"));
            RestClientException thrown = assertThrows(RestClientException.class,
                    () -> client.get(ClientRequest.<String, String>builder(String.class)
                            .uri(URI_HTTP).build()));
            assertEquals("bad uri", thrown.getCause().getMessage());
        }
    }

    @Nested
    @DisplayName("Authorization header injection")
    class Authorization {

        @Test
        @DisplayName("a plugin whose pattern matches injects the header")
        void matchingPlugin() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("body");
            pluginsOf(client).add(plugin(BEARER, "tok", "/api/**"));
            client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
            assertEquals("Bearer tok", headersAppliedByRequest().get("Authorization"));
        }

        @Test
        @DisplayName("a plugin whose patterns do not match adds nothing at all")
        void nonMatchingPlugin() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("body");
            pluginsOf(client).add(plugin(BEARER, "tok", "/admin/**"));
            client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
            verify(JettyRestClientTest.this.jettyRequest, never()).headers(any());
        }

        @Test
        @DisplayName("without any plugin no Authorization header is added")
        void noPlugins() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("body");
            client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
            verify(JettyRestClientTest.this.jettyRequest, never()).headers(any());
        }

        @Test
        @DisplayName("the auth type of the plugin is used verbatim as the scheme")
        void basicScheme() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("body");
            pluginsOf(client).add(plugin(BASIC, "abc123", "/api/**"));
            client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
            assertEquals("Basic abc123", headersAppliedByRequest().get("Authorization"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: the injected header is added next to the caller's own one, not instead")
        void callerHeaderIsNotReplaced() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("body");
            pluginsOf(client).add(plugin(BEARER, "tok", "/api/**"));
            client.get(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .header("Authorization", "Basic from-caller")
                    .build());
            HttpFields fields = headersAppliedByRequest();
            List<String> values = fields.getValuesList("Authorization");
            assertEquals(2, values.size(), String.valueOf(values));
            assertTrue(values.contains("Basic from-caller"), String.valueOf(values));
            assertTrue(values.contains("Bearer tok"), String.valueOf(values));
        }

        @Test
        @DisplayName("the path that is matched is the Jetty request path, not the whole URI")
        void pathIsMatched() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            successful("body");
            when(JettyRestClientTest.this.jettyRequest.getPath()).thenReturn("/deep/other");
            pluginsOf(client).add(plugin(BEARER, "tok", "/api/**"));
            client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
            verify(JettyRestClientTest.this.jettyRequest, never()).headers(any());
        }
    }

    @Nested
    @DisplayName("#doExecute with debug_request")
    class Debug {

        private JettyRestClient givenDebugClient() {
            JettyRestClient.JettyHttpClientConfig config = config();
            when(config.debug_request()).thenReturn(true);
            JettyRestClient client = givenClient(config);
            jettyClientOf(client);
            return client;
        }

        @Test
        @DisplayName("the debug path still sends once and maps the response")
        void sendsOnceAndMaps() throws Exception {
            JettyRestClient client = givenDebugClient();
            successful("debug-body");
            ClientResponse<String> mapped = client.get(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP).build());
            verify(JettyRestClientTest.this.jettyRequest, times(1)).send();
            assertEquals("debug-body", mapped.getContent());
            assertEquals(200, mapped.getStatus());
        }

        @Test
        @DisplayName("the request and the response are written to the log")
        void logsBothSides() throws Exception {
            String out = captureStandardStreams(() -> {
                JettyRestClient client = givenDebugClient();
                successful("debug-body");
                client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
            });
            assertTrue(out.contains("<<==================== Request Processing Start"), out);
            assertTrue(out.contains("Request URI: " + URI_HTTP), out);
            assertTrue(out.contains("<<==================== Response"), out);
            assertTrue(out.contains("Response Body: debug-body"), out);
            assertTrue(out.contains("<<==================== Request Processing Complete"), out);
        }

        @Test
        @DisplayName("an upstream MDC request id is reused and removed again")
        void mdcIdIsReusedAndRemoved() throws Exception {
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn("upstream-id");
                JettyRestClient client = givenDebugClient();
                successful("body");
                client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
                mdc.verify(() -> MDC.get(MDC_ATTR));
                mdc.verify(() -> MDC.remove(MDC_ATTR));
                mdc.verify(() -> MDC.put(anyString(), anyString()), never());
            }
        }

        @Test
        @DisplayName("without an MDC entry a request id is generated, published and removed again")
        void mdcIdIsGeneratedWhenMissing() throws Exception {
            ArgumentCaptor<String> generated = ArgumentCaptor.forClass(String.class);
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn(null);
                JettyRestClient client = givenDebugClient();
                successful("body");
                client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
                mdc.verify(() -> MDC.put(eq(MDC_ATTR), generated.capture()));
                mdc.verify(() -> MDC.remove(MDC_ATTR));
            }
            assertDoesNotThrow(() -> UUID.fromString(generated.getValue()));
        }

        @Test
        @DisplayName("the configured MDC attribute name is the one that is read and removed")
        void configuredMdcAttribute() throws Exception {
            JettyRestClient.JettyHttpClientConfig config = config();
            when(config.debug_request()).thenReturn(true);
            when(config.mdc_req_id_attribute_name()).thenReturn("CUSTOM_REQ_ID");
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get("CUSTOM_REQ_ID")).thenReturn("keep-me");
                JettyRestClient client = givenClient(config);
                jettyClientOf(client);
                successful("body");
                client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
                mdc.verify(() -> MDC.remove("CUSTOM_REQ_ID"));
                mdc.verify(() -> MDC.remove(MDC_ATTR), never());
            }
        }

        @Test
        @DisplayName("the MDC entry is removed even when sending fails")
        void mdcIsCleanedUpOnFailure() throws Exception {
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn("id");
                JettyRestClient client = givenDebugClient();
                when(JettyRestClientTest.this.jettyRequest.send()).thenThrow(new InterruptedException("interrupted"));
                assertThrows(RestClientException.class,
                        () -> client.get(ClientRequest.<String, String>builder(String.class)
                                .uri(URI_HTTP).build()));
                mdc.verify(() -> MDC.remove(MDC_ATTR));
            }
        }

        @Test
        @DisplayName("SUSPECTED BUG: a bodyless response breaks the debug path, the normal path is fine")
        void bodylessResponseBreaksDebugLogging() throws Exception {
            JettyRestClient plain = givenClient(config());
            jettyClientOf(plain);
            ContentResponse empty = contentResponse(204, "No Content", HttpFields.EMPTY, null);
            when(JettyRestClientTest.this.jettyRequest.send()).thenReturn(empty);
            assertDoesNotThrow(() -> plain.get(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP).build()), "without debug the same response maps to a null body");

            JettyRestClient debugging = givenDebugClient();
            RestClientException thrown = assertThrows(RestClientException.class,
                    () -> debugging.get(ClientRequest.<String, String>builder(String.class)
                            .uri(URI_HTTP).build()));
            assertInstanceOf(NullPointerException.class, thrown.getCause());
        }

        @Test
        @DisplayName("debug mode also gets the Authorization header of a matching plugin")
        void authorizationIsInjected() throws Exception {
            JettyRestClient client = givenDebugClient();
            successful("body");
            pluginsOf(client).add(plugin(BEARER, "tok", "/api/**"));
            client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
            assertEquals("Bearer tok", headersAppliedByRequest().get("Authorization"));
        }
    }

    @Nested
    @DisplayName("#unwrap")
    class Unwrap {

        @Test
        @DisplayName("the Jetty client itself is returned for its own type")
        void ownType() {
            JettyRestClient client = givenClient(config());
            HttpClient httpClient = client.unwrap(HttpClient.class);
            assertNotNull(httpClient);
            assertSame(httpClient, client.unwrap(HttpClient.class));
        }

        @Test
        @DisplayName("any supertype of the Jetty client also works")
        void superType() {
            JettyRestClient client = givenClient(config());
            assertSame(client.unwrap(HttpClient.class), client.unwrap(Object.class));
        }

        @Test
        @DisplayName("an unrelated type yields null")
        void unrelatedType() {
            assertNull(givenClient(config()).unwrap(String.class));
        }

        @Test
        @DisplayName("the transport and the connector are not exposed through unwrap")
        void transportIsNotExposed() {
            JettyRestClient client = givenClient(config());
            assertNull(client.unwrap(HttpClientTransportOverHTTP.class));
            assertNull(client.unwrap(ClientConnector.class));
        }
    }

    @Nested
    @DisplayName("#getLogger and #stop - deactivate")
    class Lifecycle {

        @Test
        @DisplayName("the logger is the one of this class")
        void logger() {
            Logger logger = givenClient(config()).getLogger();
            assertNotNull(logger);
            assertEquals(JettyRestClient.class.getName(), logger.getName());
        }

        @Test
        @DisplayName("stopping stops the Jetty client")
        void stopStopsTheClient() throws Exception {
            JettyRestClient client = givenClient(config());
            client.stop();
            verify(client.unwrap(HttpClient.class)).stop();
        }

        @Test
        @DisplayName("a failure while stopping is logged, never rethrown")
        void stopFailureIsSwallowed() throws Exception {
            JettyRestClient client = givenClient(config());
            HttpClient httpClient = client.unwrap(HttpClient.class);
            doThrow(new IllegalStateException("already stopping")).when(httpClient).stop();
            assertDoesNotThrow(client::stop);
            verify(httpClient).stop();
        }

        @Test
        @DisplayName("stopping twice stops the client twice, it is not guarded")
        void stopTwice() throws Exception {
            JettyRestClient client = givenClient(config());
            client.stop();
            client.stop();
            verify(client.unwrap(HttpClient.class), times(2)).stop();
        }

        @Test
        @DisplayName("after stop the client can still be used, the deactivation is not enforced")
        void executeAfterStopStillWorks() throws Exception {
            JettyRestClient client = givenClient(config());
            jettyClientOf(client);
            client.stop();
            successful("late");
            ClientResponse<String> mapped = client.get(ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP).build());
            assertEquals("late", mapped.getContent());
        }

        @Test
        @DisplayName("stop does not touch the transport, it only stops the client")
        void stopDoesNotTouchTheTransport() throws Exception {
            JettyRestClient client = givenClient(config());
            client.stop();
            verify(client.unwrap(HttpClient.class)).stop();
            verify(JettyRestClientTest.this.transport, times(1)).getClientConnector();
        }
    }

    /**
     * Runs the given action with both standard streams redirected into one buffer and returns what was
     * written.
     */
    private static String captureStandardStreams(ThrowingRunnable action) throws Exception {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        java.io.PrintStream originalOut = System.out;
        java.io.PrintStream originalErr = System.err;
        java.io.PrintStream captured =
                new java.io.PrintStream(buffer, true, StandardCharsets.UTF_8);
        System.setOut(captured);
        System.setErr(captured);
        try {
            action.run();
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    /**
     * A bean the response mapping can deserialize into.
     */
    public static final class Payload {

        private String name;

        public String getName() {
            return this.name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }
}
