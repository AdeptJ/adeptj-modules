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

package com.adeptj.modules.restclient.apache.internal;

import com.adeptj.modules.restclient.apache.housekeeping.HttpClientConnectionKeepAliveStrategy;
import com.adeptj.modules.restclient.apache.housekeeping.HttpClientIdleConnectionEvictor;
import com.adeptj.modules.restclient.core.AbstractRestClient;
import com.adeptj.modules.restclient.core.ClientRequest;
import com.adeptj.modules.restclient.core.ClientResponse;
import com.adeptj.modules.restclient.core.HttpMethod;
import com.adeptj.modules.restclient.core.RestClient;
import com.adeptj.modules.restclient.core.RestClientException;
import com.adeptj.modules.restclient.core.RestClientInitializationException;
import com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.HttpEntityEnclosingRequest;
import org.apache.http.HttpVersion;
import org.apache.http.client.ClientProtocolException;
import org.apache.http.client.ResponseHandler;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.conn.ConnectionKeepAliveStrategy;
import org.apache.http.conn.HttpClientConnectionManager;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.impl.conn.PoolingHttpClientConnectionManager;
import org.apache.http.message.BasicHttpResponse;
import org.apache.http.message.BasicHeader;
import org.apache.http.message.BasicStatusLine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.Logger;
import org.slf4j.MDC;

import java.io.Closeable;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ApacheRestClient}.
 *
 * <p>The whole Apache client is kept offline: {@link HttpClients#custom()} is stubbed to hand back a
 * mocked {@link HttpClientBuilder} whose {@code build()} produces a mocked
 * {@link CloseableHttpClient}, and {@link java.util.concurrent.Executors} is stubbed so that not a single
 * background thread is ever started. Requests are still built for real by {@code ApacheRequestFactory}
 * and are then captured from the mocked transport.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ApacheRestClient")
class ApacheRestClientTest {

    private static final String MDC_ATTR = "APACHE_HTTP_CLIENT_REQ_ID";

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    private final HttpClientBuilder clientBuilder = mock(HttpClientBuilder.class, RETURNS_SELF);

    private final CloseableHttpClient transport = mock(CloseableHttpClient.class);

    private final ScheduledExecutorService executorService = mock(ScheduledExecutorService.class);

    private RuntimeException buildFailure;

    private RuntimeException scheduleFailure;

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    // ------------------------------- scaffolding -------------------------------

    private interface ClientBody {
        void accept(ApacheRestClient client) throws Exception;
    }

    private ApacheRestClient.ApacheHttpClientConfig config() {
        ApacheRestClient.ApacheHttpClientConfig config =
                mock(ApacheRestClient.ApacheHttpClientConfig.class);
        when(config.skip_hostname_verification()).thenReturn(false);
        when(config.disable_cookie_management()).thenReturn(false);
        when(config.connect_timeout()).thenReturn(300_000);
        when(config.connection_request_timeout()).thenReturn(60_000);
        when(config.socket_timeout()).thenReturn(300_000);
        when(config.max_idle_time()).thenReturn(60_000L);
        when(config.max_total()).thenReturn(100);
        when(config.idle_timeout()).thenReturn(60);
        when(config.max_per_route()).thenReturn(10);
        when(config.validate_after_inactivity()).thenReturn(5_000);
        when(config.debug_request()).thenReturn(false);
        when(config.mdc_req_id_attribute_name()).thenReturn(MDC_ATTR);
        return config;
    }

    /**
     * Builds a client whose transport and executor are mocks, runs the body, then closes the static mocks.
     */
    private void givenClient(ApacheRestClient.ApacheHttpClientConfig config, ClientBody body) throws Exception {
        try (MockedStatic<HttpClients> httpClients = mockStatic(HttpClients.class);
             MockedStatic<java.util.concurrent.Executors> executors =
                     mockStatic(java.util.concurrent.Executors.class)) {
            httpClients.when(HttpClients::custom).thenReturn(this.clientBuilder);
            executors.when(java.util.concurrent.Executors::newSingleThreadScheduledExecutor)
                    .thenReturn(this.executorService);
            if (this.buildFailure == null) {
                doReturn(this.transport).when(this.clientBuilder).build();
            } else {
                doThrow(this.buildFailure).when(this.clientBuilder).build();
            }
            if (this.scheduleFailure != null) {
                doThrow(this.scheduleFailure).when(this.executorService)
                        .scheduleAtFixedRate(any(Runnable.class), anyLong(), anyLong(), any(TimeUnit.class));
            }
            body.accept(new ApacheRestClient(config));
        }
    }

    private ClientResponse<String> canned() {
        ClientResponse<String> response = new ClientResponse<>();
        response.setStatus(200);
        response.setContent("canned");
        return response;
    }

    @SuppressWarnings("unchecked")
    private void transportReturns(ClientResponse<String> response) throws Exception {
        doReturn(response).when(this.transport)
                .execute(any(HttpUriRequest.class), any(ResponseHandler.class));
    }

    @SuppressWarnings("unchecked")
    private HttpUriRequest capturedApacheRequest() throws Exception {
        ArgumentCaptor<HttpUriRequest> captor = ArgumentCaptor.forClass(HttpUriRequest.class);
        verify(this.transport).execute(captor.capture(), any(ResponseHandler.class));
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private ResponseHandler<ClientResponse<String>> capturedHandler() throws Exception {
        ArgumentCaptor<ResponseHandler> captor = ArgumentCaptor.forClass(ResponseHandler.class);
        verify(this.transport).execute(any(HttpUriRequest.class), captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private static List<AuthorizationHeaderPlugin> pluginsOf(ApacheRestClient client) throws Exception {
        Field field = AbstractRestClient.class.getDeclaredField("authorizationHeaderPlugins");
        field.setAccessible(true);
        return (List<AuthorizationHeaderPlugin>) field.get(client);
    }

    private static Object privateField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static AuthorizationHeaderPlugin bearerPlugin(String value, String... patterns) {
        AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
        when(plugin.getPathPatterns()).thenReturn(List.of(patterns));
        when(plugin.getType()).thenReturn(BEARER);
        when(plugin.getValue()).thenReturn(value);
        return plugin;
    }

    // ------------------------------- tests -------------------------------

    @Nested
    @DisplayName("#ApacheRestClient(ApacheHttpClientConfig) - activate")
    class Activate {

        @Test
        @DisplayName("the connection pool settings reach the pooling connection manager")
        void poolSettings() throws Exception {
            givenClient(config(), client -> {
                ArgumentCaptor<HttpClientConnectionManager> captor =
                        ArgumentCaptor.forClass(HttpClientConnectionManager.class);
                verify(ApacheRestClientTest.this.clientBuilder).setConnectionManager(captor.capture());
                PoolingHttpClientConnectionManager cm =
                        (PoolingHttpClientConnectionManager) captor.getValue();
                assertEquals(100, cm.getMaxTotal());
                assertEquals(10, cm.getDefaultMaxPerRoute());
                assertEquals(5_000, cm.getValidateAfterInactivity());
            });
        }

        @Test
        @DisplayName("the three timeouts become the default request config")
        void requestConfig() throws Exception {
            givenClient(config(), client -> {
                ArgumentCaptor<RequestConfig> captor = ArgumentCaptor.forClass(RequestConfig.class);
                verify(ApacheRestClientTest.this.clientBuilder).setDefaultRequestConfig(captor.capture());
                RequestConfig built = captor.getValue();
                assertEquals(300_000, built.getConnectTimeout());
                assertEquals(60_000, built.getConnectionRequestTimeout());
                assertEquals(300_000, built.getSocketTimeout());
            });
        }

        @Test
        @DisplayName("the keep alive strategy is the AdeptJ one, built from max_idle_time")
        void keepAliveStrategy() throws Exception {
            ApacheRestClient.ApacheHttpClientConfig config = config();
            when(config.max_idle_time()).thenReturn(12_345L);
            givenClient(config, client -> {
                ArgumentCaptor<ConnectionKeepAliveStrategy> captor =
                        ArgumentCaptor.forClass(ConnectionKeepAliveStrategy.class);
                verify(ApacheRestClientTest.this.clientBuilder).setKeepAliveStrategy(captor.capture());
                assertInstanceOf(HttpClientConnectionKeepAliveStrategy.class, captor.getValue());
                BasicHttpResponse response = new BasicHttpResponse(HttpVersion.HTTP_1_1, 200, "OK");
                assertEquals(12_345L, captor.getValue().getKeepAliveDuration(response, null));
            });
        }

        @Test
        @DisplayName("cookie management is disabled only when the config asks for it")
        void cookieManagementDisabled() throws Exception {
            ApacheRestClient.ApacheHttpClientConfig config = config();
            when(config.disable_cookie_management()).thenReturn(true);
            givenClient(config, client -> verify(ApacheRestClientTest.this.clientBuilder)
                    .disableCookieManagement());
        }

        @Test
        @DisplayName("cookie management is left alone by default")
        void cookieManagementKept() throws Exception {
            givenClient(config(), client -> verify(ApacheRestClientTest.this.clientBuilder, never())
                    .disableCookieManagement());
        }

        @Test
        @DisplayName("both connection manager variants are built without touching the network")
        void bothConnectionManagers() throws Exception {
            for (boolean skip : new boolean[]{false, true}) {
                HttpClientBuilder builder = mock(HttpClientBuilder.class, RETURNS_SELF);
                ApacheRestClient.ApacheHttpClientConfig config = config();
                when(config.skip_hostname_verification()).thenReturn(skip);
                try (MockedStatic<HttpClients> httpClients = mockStatic(HttpClients.class);
                     MockedStatic<java.util.concurrent.Executors> executors =
                             mockStatic(java.util.concurrent.Executors.class)) {
                    httpClients.when(HttpClients::custom).thenReturn(builder);
                    executors.when(java.util.concurrent.Executors::newSingleThreadScheduledExecutor)
                            .thenReturn(ApacheRestClientTest.this.executorService);
                    doReturn(ApacheRestClientTest.this.transport).when(builder).build();
                    new ApacheRestClient(config);
                    ArgumentCaptor<HttpClientConnectionManager> captor =
                            ArgumentCaptor.forClass(HttpClientConnectionManager.class);
                    verify(builder).setConnectionManager(captor.capture());
                    assertInstanceOf(PoolingHttpClientConnectionManager.class, captor.getValue());
                }
            }
        }

        @Test
        @DisplayName("the evictor is scheduled with the idle timeout and twice that as initial delay")
        void evictorSchedule() throws Exception {
            ApacheRestClient.ApacheHttpClientConfig config = config();
            when(config.idle_timeout()).thenReturn(30);
            givenClient(config, client -> verify(ApacheRestClientTest.this.executorService).scheduleAtFixedRate(
                    any(HttpClientIdleConnectionEvictor.class), eq(60L), eq(30L), eq(TimeUnit.SECONDS)));
        }

        @Test
        @DisplayName("the scheduled task really is the evictor over the pool that was handed to the client")
        void scheduledTaskIsTheEvictor() throws Exception {
            givenClient(config(), client -> {
                ArgumentCaptor<HttpClientConnectionManager> captor =
                        ArgumentCaptor.forClass(HttpClientConnectionManager.class);
                verify(ApacheRestClientTest.this.clientBuilder).setConnectionManager(captor.capture());
                ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
                verify(ApacheRestClientTest.this.executorService)
                        .scheduleAtFixedRate(task.capture(), anyLong(), anyLong(), any(TimeUnit.class));
                assertInstanceOf(HttpClientIdleConnectionEvictor.class, task.getValue());
                PoolingHttpClientConnectionManager cm =
                        (PoolingHttpClientConnectionManager) captor.getValue();
                assertDoesNotThrow(task.getValue()::run);
                assertEquals(0, cm.getTotalStats().getLeased());
                assertEquals(100, cm.getTotalStats().getMax());
            });
        }

        @Test
        @DisplayName("the evictor instance stored on the client is the scheduled one")
        void evictorFieldIsTheScheduledOne() throws Exception {
            givenClient(config(), client -> {
                ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
                verify(ApacheRestClientTest.this.executorService)
                        .scheduleAtFixedRate(task.capture(), anyLong(), anyLong(), any(TimeUnit.class));
                assertSame(task.getValue(), privateField(client, "evictor"));
            });
        }

        @Test
        @DisplayName("a client that cannot be built fails the activation")
        void buildFailure() {
            ApacheRestClientTest.this.buildFailure = new IllegalStateException("no client for you");
            RestClientInitializationException thrown = assertThrows(RestClientInitializationException.class,
                    () -> givenClient(config(), client -> {
                    }));
            assertSame(ApacheRestClientTest.this.buildFailure, thrown.getCause());
        }

        @Test
        @DisplayName("a rejected eviction schedule fails the activation too")
        void scheduleFailure() {
            ApacheRestClientTest.this.scheduleFailure = new RejectedExecutionException("pool shut down");
            RestClientInitializationException thrown = assertThrows(RestClientInitializationException.class,
                    () -> givenClient(config(), client -> {
                    }));
            assertSame(ApacheRestClientTest.this.scheduleFailure, thrown.getCause());
        }

        @Test
        @DisplayName("the config is read exactly as many times as the code needs it")
        void configIsRead() throws Exception {
            ApacheRestClient.ApacheHttpClientConfig config = config();
            givenClient(config, client -> {
                verify(config).debug_request();
                verify(config).mdc_req_id_attribute_name();
                verify(config).skip_hostname_verification();
                verify(config).max_per_route();
                verify(config).max_total();
                verify(config).validate_after_inactivity();
                verify(config).connect_timeout();
                verify(config).connection_request_timeout();
                verify(config).socket_timeout();
                verify(config).max_idle_time();
                verify(config).idle_timeout();
            });
        }

        @Test
        @DisplayName("the client is a RestClient")
        void implementsRestClient() throws Exception {
            givenClient(config(), client -> assertInstanceOf(RestClient.class, client));
        }
    }

    @Nested
    @DisplayName("#doExecute")
    class DoExecute {

        @Test
        @DisplayName("the Apache response is returned to the caller")
        void returnsTheResponse() throws Exception {
            ClientResponse<String> canned = canned();
            givenClient(config(), client -> {
                transportReturns(canned);
                assertSame(canned, client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build()));
            });
        }

        @ParameterizedTest(name = "{0}()")
        @CsvSource(delimiter = '|', textBlock = """
                'get'    | 'GET'
                'post'   | 'POST'
                'put'    | 'PUT'
                'patch'  | 'PATCH'
                'delete' | 'DELETE'
                """)
        @DisplayName("every verb reaches the transport with the right HTTP method")
        void verbs(String verb, String expectedMethod) throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                ClientRequest<String, String> request =
                        ClientRequest.<String, String>builder().uri(URI_HTTP).build();
                switch (verb) {
                    case "get" -> client.get(request);
                    case "post" -> client.post(request);
                    case "put" -> client.put(request);
                    case "patch" -> client.patch(request);
                    default -> client.delete(request);
                }
                assertEquals(expectedMethod, capturedApacheRequest().getMethod());
            });
        }

        @Test
        @DisplayName("headers, query params and the body are all carried into the Apache request")
        void fullRequest() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                client.post(ClientRequest.<String, String>builder()
                        .uri(URI_HTTP)
                        .header("X-Tenant", "acme")
                        .queryParam("page", "2")
                        .body("{\"a\":1}")
                        .build());
                HttpUriRequest apacheRequest = capturedApacheRequest();
                assertEquals("acme", apacheRequest.getFirstHeader("X-Tenant").getValue());
                assertEquals("page=2", apacheRequest.getURI().getRawQuery());
                assertInstanceOf(HttpEntityEnclosingRequest.class, apacheRequest);
                HttpEntity entity = ((HttpEntityEnclosingRequest) apacheRequest).getEntity();
                assertEquals("{\"a\":1}", new String(entity.getContent().readAllBytes(),
                        StandardCharsets.UTF_8));
            });
        }

        @Test
        @DisplayName("the response handler handed to HttpClient maps an Apache response into ClientResponse")
        void handlerMapsTheResponse() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
                ResponseHandler<ClientResponse<String>> handler = capturedHandler();
                BasicHttpResponse apacheResponse =
                        new BasicHttpResponse(HttpVersion.HTTP_1_1, 201, "Created");
                apacheResponse.setEntity(new StringEntity("created-body", ContentType.APPLICATION_JSON));
                apacheResponse.setHeader("X-Trace", "t1");
                ClientResponse<String> mapped = handler.handleResponse(apacheResponse);
                assertEquals(201, mapped.getStatus());
                assertEquals("Created", mapped.getReason());
                assertEquals("created-body", mapped.getContent());
                assertEquals("t1", mapped.getHeaders().get("X-Trace"));
            });
        }

        @Test
        @DisplayName("an IOException from the transport is wrapped in a RestClientException")
        void ioFailure() throws Exception {
            givenClient(config(), client -> {
                IOException cause = new IOException("connection reset");
                doThrow(cause).when(ApacheRestClientTest.this.transport)
                        .execute(any(HttpUriRequest.class), any(ResponseHandler.class));
                RestClientException thrown = assertThrows(RestClientException.class,
                        () -> client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build()));
                assertSame(cause, thrown.getCause());
            });
        }

        @Test
        @DisplayName("a protocol error is wrapped the same way")
        void protocolFailure() throws Exception {
            givenClient(config(), client -> {
                ClientProtocolException cause = new ClientProtocolException("no route to host");
                doThrow(cause).when(ApacheRestClientTest.this.transport)
                        .execute(any(HttpUriRequest.class), any(ResponseHandler.class));
                RestClientException thrown = assertThrows(RestClientException.class,
                        () -> client.execute(ClientRequest.<String, String>builder()
                                .uri(URI_HTTP).method(HttpMethod.GET).build()));
                assertSame(cause, thrown.getCause());
            });
        }

        @Test
        @DisplayName("a handler failure surfaces as RestClientException, not as an IOException")
        void handlerFailure() throws Exception {
            givenClient(config(), client -> {
                IllegalArgumentException cause = new IllegalArgumentException("HTTP entity is null!");
                doThrow(cause).when(ApacheRestClientTest.this.transport)
                        .execute(any(HttpUriRequest.class), any(ResponseHandler.class));
                RestClientException thrown = assertThrows(RestClientException.class,
                        () -> client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build()));
                assertSame(cause, thrown.getCause());
            });
        }

        @Test
        @DisplayName("nothing is executed when no HttpMethod is set")
        void noMethod() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                assertThrows(RestClientException.class,
                        () -> client.execute(ClientRequest.<String, String>builder().uri(URI_HTTP).build()));
                verify(ApacheRestClientTest.this.transport, never())
                        .execute(any(HttpUriRequest.class), any(ResponseHandler.class));
            });
        }
    }

    @Nested
    @DisplayName("Authorization header injection")
    class Authorization {

        @Test
        @DisplayName("a matching plugin path injects the header before the call")
        void injectsHeader() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                pluginsOf(client).add(bearerPlugin("tok", "/api/**"));
                client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build());
                Header header = capturedApacheRequest().getFirstHeader("Authorization");
                assertNotNull(header);
                assertEquals("Bearer tok", header.getValue());
            });
        }

        @Test
        @DisplayName("without any plugin no Authorization header is added")
        void noPlugins() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build());
                assertNull(capturedApacheRequest().getFirstHeader("Authorization"));
            });
        }

        @Test
        @DisplayName("a plugin whose patterns do not match adds nothing")
        void nonMatchingPlugin() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                pluginsOf(client).add(bearerPlugin("tok", "/admin/**"));
                client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build());
                assertNull(capturedApacheRequest().getFirstHeader("Authorization"));
            });
        }

        @Test
        @DisplayName("the caller's own Authorization header is left in place when nothing matches")
        void callerHeaderSurvives() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                client.get(ClientRequest.<String, String>builder()
                        .uri(URI_HTTP)
                        .header("Authorization", "Basic abc")
                        .build());
                assertEquals("Basic abc", capturedApacheRequest().getFirstHeader("Authorization").getValue());
            });
        }
    }

    @Nested
    @DisplayName("#doExecute with debug_request")
    class Debug {

        private CloseableHttpResponse apacheResponse(String body) {
            CloseableHttpResponse response = mock(CloseableHttpResponse.class);
            when(response.getStatusLine())
                    .thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));
            when(response.getAllHeaders()).thenReturn(new Header[]{
                    new BasicHeader("Content-Type", "application/json")});
            when(response.getEntity()).thenReturn(new StringEntity(body, ContentType.APPLICATION_JSON));
            return response;
        }

        @SuppressWarnings("unchecked")
        private void givenDebugClient(ClientBody body) throws Exception {
            ApacheRestClient.ApacheHttpClientConfig config = config();
            when(config.debug_request()).thenReturn(true);
            givenClient(config, body);
        }

        @Test
        @DisplayName("the debug path uses the plain execute and maps the response itself")
        void mapsTheResponse() throws Exception {
            givenDebugClient(client -> {
                doReturn(apacheResponse("debug-body")).when(ApacheRestClientTest.this.transport)
                        .execute(any(HttpUriRequest.class));
                ClientResponse<String> mapped = client.get(ClientRequest.<String, String>builder(String.class)
                        .uri(URI_HTTP)
                        .build());
                assertEquals(200, mapped.getStatus());
                assertEquals("OK", mapped.getReason());
                assertEquals("debug-body", mapped.getContent());
                assertEquals("application/json", mapped.getHeaders().get("Content-Type"));
            });
        }

        @Test
        @DisplayName("the response handler variant is never used in debug mode")
        void doesNotUseTheHandler() throws Exception {
            givenDebugClient(client -> {
                doReturn(apacheResponse("x")).when(ApacheRestClientTest.this.transport)
                        .execute(any(HttpUriRequest.class));
                client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build());
                verify(ApacheRestClientTest.this.transport, never())
                        .execute(any(HttpUriRequest.class), any(ResponseHandler.class));
            });
        }

        @Test
        @DisplayName("an upstream request id from the MDC is reused and removed again")
        void mdcIdIsReusedAndRemoved() throws Exception {
            // The SLF4J binding on the classpath is slf4j-simple, whose MDC adapter is a no-op, so the
            // interactions are verified on a mocked MDC instead of on stored values.
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn("upstream-id");
                givenDebugClient(client -> {
                    doReturn(apacheResponse("x")).when(ApacheRestClientTest.this.transport)
                            .execute(any(HttpUriRequest.class));
                    assertDoesNotThrow(() -> client.get(ClientRequest.<String, String>builder()
                            .uri(URI_HTTP).build()));
                });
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
                givenDebugClient(client -> {
                    doReturn(apacheResponse("x")).when(ApacheRestClientTest.this.transport)
                            .execute(any(HttpUriRequest.class));
                    assertDoesNotThrow(() -> client.get(ClientRequest.<String, String>builder()
                            .uri(URI_HTTP).build()));
                });
                mdc.verify(() -> MDC.put(eq(MDC_ATTR), generated.capture()));
                mdc.verify(() -> MDC.remove(MDC_ATTR));
            }
            assertDoesNotThrow(() -> UUID.fromString(generated.getValue()));
        }

        @Test
        @DisplayName("the configured MDC attribute name is the only one that gets cleaned")
        void configuredMdcAttribute() throws Exception {
            ApacheRestClient.ApacheHttpClientConfig config = config();
            when(config.debug_request()).thenReturn(true);
            when(config.mdc_req_id_attribute_name()).thenReturn("CUSTOM_REQ_ID");
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get("CUSTOM_REQ_ID")).thenReturn("keep-me");
                givenClient(config, client -> {
                    doReturn(apacheResponse("x")).when(ApacheRestClientTest.this.transport)
                            .execute(any(HttpUriRequest.class));
                    assertDoesNotThrow(() -> client.get(ClientRequest.<String, String>builder()
                            .uri(URI_HTTP).build()));
                });
                mdc.verify(() -> MDC.remove("CUSTOM_REQ_ID"));
                mdc.verify(() -> MDC.remove("APACHE_HTTP_CLIENT_REQ_ID"), never());
            }
        }

        @Test
        @DisplayName("the response entity is consumed even though the body was already mapped")
        void entityIsRepeatableAfterwards() throws Exception {
            givenDebugClient(client -> {
                StringEntity entity = new StringEntity("twice", ContentType.APPLICATION_JSON);
                CloseableHttpResponse response = mock(CloseableHttpResponse.class);
                when(response.getStatusLine()).thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));
                when(response.getAllHeaders()).thenReturn(new Header[0]);
                when(response.getEntity()).thenReturn(entity);
                doReturn(response).when(ApacheRestClientTest.this.transport).execute(any(HttpUriRequest.class));
                client.get(ClientRequest.<String, String>builder(String.class).uri(URI_HTTP).build());
                assertTrue(entity.isRepeatable());
            });
        }

        @Test
        @DisplayName("an IOException in debug mode is wrapped the same way")
        void ioFailure() throws Exception {
            givenDebugClient(client -> {
                IOException cause = new IOException("reset");
                doThrow(cause).when(ApacheRestClientTest.this.transport).execute(any(HttpUriRequest.class));
                RestClientException thrown = assertThrows(RestClientException.class,
                        () -> client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build()));
                assertSame(cause, thrown.getCause());
            });
        }

        @Test
        @DisplayName("the MDC entry is removed even when the call fails")
        void mdcIsCleanedUpOnFailure() throws Exception {
            try (MockedStatic<MDC> mdc = mockStatic(MDC.class)) {
                mdc.when(() -> MDC.get(MDC_ATTR)).thenReturn("id");
                givenDebugClient(client -> {
                    doThrow(new IOException("reset")).when(ApacheRestClientTest.this.transport)
                            .execute(any(HttpUriRequest.class));
                assertThrows(RestClientException.class,
                        () -> client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build()));
                });
                mdc.verify(() -> MDC.remove(MDC_ATTR));
            }
        }

        @Test
        @DisplayName("the Authorization header is injected in debug mode as well")
        void authorizationIsInjected() throws Exception {
            @SuppressWarnings("unchecked")
            ArgumentCaptor<HttpUriRequest> captor = ArgumentCaptor.forClass(HttpUriRequest.class);
            givenDebugClient(client -> {
                doReturn(apacheResponse("x")).when(ApacheRestClientTest.this.transport)
                        .execute(any(HttpUriRequest.class));
                pluginsOf(client).add(bearerPlugin("tok", "/api/**"));
                client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build());
                verify(ApacheRestClientTest.this.transport).execute(captor.capture());
                assertEquals("Bearer tok", captor.getValue().getFirstHeader("Authorization").getValue());
            });
        }
    }

    @Nested
    @DisplayName("#unwrap")
    class Unwrap {

        @Test
        @DisplayName("the Apache client itself is returned for its own type")
        void ownType() throws Exception {
            givenClient(config(), client ->
                    assertSame(ApacheRestClientTest.this.transport, client.unwrap(CloseableHttpClient.class)));
        }

        @Test
        @DisplayName("an interface the Apache client implements also works")
        void superType() throws Exception {
            givenClient(config(), client ->
                    assertSame(ApacheRestClientTest.this.transport, client.unwrap(Object.class)));
        }

        @Test
        @DisplayName("Closeable is one of the implemented interfaces")
        void closeable() throws Exception {
            givenClient(config(), client ->
                    assertSame(ApacheRestClientTest.this.transport, client.unwrap(Closeable.class)));
        }

        @Test
        @DisplayName("an unrelated type yields null")
        void unrelatedType() throws Exception {
            givenClient(config(), client -> assertNull(client.unwrap(String.class)));
        }

        @Test
        @DisplayName("the connection manager is not exposed through unwrap")
        void connectionManagerIsNotExposed() throws Exception {
            givenClient(config(), client ->
                    assertNull(client.unwrap(PoolingHttpClientConnectionManager.class)));
        }
    }

    @Nested
    @DisplayName("#getLogger and #stop - deactivate")
    class Lifecycle {

        @Test
        @DisplayName("the logger is the one of this class")
        void logger() throws Exception {
            givenClient(config(), client -> {
                Logger logger = client.getLogger();
                assertNotNull(logger);
                assertEquals(ApacheRestClient.class.getName(), logger.getName());
            });
        }

        @Test
        @DisplayName("stopping shuts the executor down, unsets the pool and closes the client")
        void stopClosesEverything() throws Exception {
            givenClient(config(), client -> {
                HttpClientIdleConnectionEvictor evictor =
                        (HttpClientIdleConnectionEvictor) privateField(client, "evictor");
                client.stop();
                verify(ApacheRestClientTest.this.executorService).shutdown();
                verify(ApacheRestClientTest.this.transport).close();
                assertSame(ApacheRestClientTest.this.executorService,
                        privateField(client, "executorService"));
                assertDoesNotThrow(evictor::run);
            });
        }

        @Test
        @DisplayName("a failure while closing the client is logged, never rethrown")
        void closeFailureIsSwallowed() throws Exception {
            givenClient(config(), client -> {
                doThrow(new IOException("close failed")).when(ApacheRestClientTest.this.transport).close();
                assertDoesNotThrow(client::stop);
                verify(ApacheRestClientTest.this.executorService).shutdown();
            });
        }

        @Test
        @DisplayName("a failure while shutting the executor down does not stop the client from closing")
        void executorFailureIsSwallowed() throws Exception {
            givenClient(config(), client -> {
                doThrow(new SecurityException("no permission")).when(ApacheRestClientTest.this.executorService)
                        .shutdown();
                assertDoesNotThrow(client::stop);
                verify(ApacheRestClientTest.this.transport).close();
            });
        }

        @Test
        @DisplayName("stopping twice closes the client twice, it is not guarded")
        void stopTwice() throws Exception {
            givenClient(config(), client -> {
                client.stop();
                client.stop();
                verify(ApacheRestClientTest.this.transport, times(2)).close();
            });
        }

        @Test
        @DisplayName("the executor is shut down but not awaited, so stop does not block")
        void stopDoesNotAwait() throws Exception {
            givenClient(config(), client -> {
                client.stop();
                verify(ApacheRestClientTest.this.executorService, never()).awaitTermination(anyLong(),
                        any(TimeUnit.class));
                verify(ApacheRestClientTest.this.executorService, never()).shutdownNow();
            });
        }

        @Test
        @DisplayName("after stop the client can still execute, the deactivation is not enforced")
        void executeAfterStopStillWorks() throws Exception {
            givenClient(config(), client -> {
                client.stop();
                ClientResponse<String> canned = canned();
                transportReturns(canned);
                assertSame(canned, client.get(ClientRequest.<String, String>builder().uri(URI_HTTP).build()));
            });
        }
    }

    @Nested
    @DisplayName("request shape")
    class RequestShape {

        @ParameterizedTest(name = "{0}")
        @EnumSource(HttpMethod.class)
        @DisplayName("the verb on the wire is the verb that was asked for")
        void verbIsKept(HttpMethod method) throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                client.execute(ClientRequest.<String, String>builder().uri(URI_HTTP).method(method).build());
                assertEquals(method.name(), capturedApacheRequest().getMethod());
            });
        }

        @Test
        @DisplayName("an https URI is accepted untouched")
        void httpsUri() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                client.get(ClientRequest.<String, String>builder()
                        .uri(URI.create("https://example.invalid:8443/api/x")).build());
                assertEquals("https://example.invalid:8443/api/x", capturedApacheRequest().getURI().toString());
            });
        }

        @Test
        @DisplayName("URI variables are not substituted, the URI is used as it was built")
        void uriVariablesAreIgnored() throws Exception {
            givenClient(config(), client -> {
                transportReturns(canned());
                client.get(ClientRequest.<String, String>builder()
                        .uri(URI.create("http://localhost:8080/api/users/%7Bid%7D"))
                        .uriVariables("id", 7)
                        .build());
                assertEquals("/api/users/%7Bid%7D", capturedApacheRequest().getURI().getRawPath(),
                        "uriVariables are never substituted into the URI");
            });
        }
    }
}
