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

package com.adeptj.modules.security.core.internal;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.service.servlet.whiteboard.Preprocessor;
import org.slf4j.MDC;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static com.adeptj.modules.security.core.SecurityConstants.KEY_REQUEST_ID;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link RequestIdInitializer}.
 *
 * <p>The single job of this {@code Preprocessor} is to keep a fresh request id in the SLF4J
 * {@link MDC} for exactly the duration of the chain. The SLF4J simple binding that runs the tests
 * ships a NOP MDC adapter, so {@link MDC} is mocked statically: that is what makes the put/remove
 * pair observable and keeps the assertions deterministic. Nothing here logs at debug level, so the
 * debug branch that casts the {@code ServletRequest} to {@code HttpServletRequest} is not taken.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RequestIdInitializer")
class RequestIdInitializerTest {

    @Mock
    private HttpServletRequest request;

    @Mock
    private ServletResponse response;

    @Mock
    private FilterChain chain;

    private final RequestIdInitializer initializer = new RequestIdInitializer();

    /**
     * Records the order in which the MDC is written and the chain is invoked.
     */
    private List<String> callOrder;

    /**
     * Every value published under the request id key, in order.
     */
    private List<String> publishedIds;

    private MockedStatic<MDC> mockMdc() {
        callOrder = new ArrayList<>(3);
        publishedIds = new ArrayList<>(2);
        MockedStatic<MDC> mdc = mockStatic(MDC.class);
        mdc.when(() -> MDC.put(eq(KEY_REQUEST_ID), anyString())).thenAnswer(invocation -> {
            callOrder.add("put");
            publishedIds.add(invocation.getArgument(1));
            return null;
        });
        mdc.when(() -> MDC.remove(KEY_REQUEST_ID)).thenAnswer(invocation -> {
            callOrder.add("remove");
            return null;
        });
        return mdc;
    }

    private void recordChain() throws ServletException, IOException {
        doAnswer(invocation -> callOrder.add("chain")).when(chain)
                .doFilter(any(ServletRequest.class), any(ServletResponse.class));
    }

    @Nested
    @DisplayName("#doFilter(ServletRequest, ServletResponse, FilterChain)")
    class DoFilter {

        @Test
        @DisplayName("publishes the id before the chain runs and removes it right afterwards")
        void publishesAndRemovesTheId() throws Exception {
            recordChain();
            try (MockedStatic<MDC> mdc = mockMdc()) {
                initializer.doFilter(request, response, chain);

                assertEquals(List.of("put", "chain", "remove"), callOrder);
                mdc.verify(() -> MDC.put(eq(KEY_REQUEST_ID), anyString()));
                mdc.verify(() -> MDC.remove(KEY_REQUEST_ID));
            }
            verify(chain).doFilter(request, response);
        }

        @Test
        @DisplayName("the published id is a well formed random UUID")
        void idIsAValidUuid() throws Exception {
            recordChain();
            try (MockedStatic<MDC> ignored = mockMdc()) {
                initializer.doFilter(request, response, chain);
            }
            assertEquals(1, publishedIds.size());
            String id = publishedIds.get(0);
            assertDoesNotThrow(() -> {
                UUID.fromString(id);
            }, id);
            assertFalse(id.contains(" "), id);
            assertEquals(id, UUID.fromString(id).toString());
        }

        @Test
        @DisplayName("two requests never share the same id, and the id is a version 4 UUID")
        void idsDifferBetweenRequests() throws Exception {
            recordChain();
            try (MockedStatic<MDC> ignored = mockMdc()) {
                initializer.doFilter(request, response, chain);
                initializer.doFilter(request, response, chain);
            }
            assertEquals(2, publishedIds.size());
            assertNotEquals(publishedIds.get(0), publishedIds.get(1));
            assertEquals(4, UUID.fromString(publishedIds.get(1)).version());
        }

        @ParameterizedTest(name = "a chain that fails with {0} still cleans the MDC up")
        @MethodSource("chainFailures")
        void cleanUpHappensWhateverTheChainThrows(Throwable failure) throws Exception {
            doThrow(failure).when(chain).doFilter(any(ServletRequest.class), any(ServletResponse.class));

            try (MockedStatic<MDC> mdc = mockMdc()) {
                assertThrows(failure.getClass(), () -> initializer.doFilter(request, response, chain));
                assertEquals(List.of("put", "remove"), callOrder);
                mdc.verify(() -> MDC.remove(KEY_REQUEST_ID));
            }
        }

        static Stream<Arguments> chainFailures() {
            return Stream.of(
                    arguments(new IOException("broken pipe")),
                    arguments(new ServletException("filter blew up")),
                    arguments(new IllegalStateException("boom")));
        }

        @Test
        @DisplayName("the very same request and response objects reach the chain")
        void passesTheSameObjectsToTheChain() throws Exception {
            try (MockedStatic<MDC> ignored = mockMdc()) {
                initializer.doFilter(request, response, chain);
            }
            ArgumentCaptor<ServletRequest> sent = ArgumentCaptor.forClass(ServletRequest.class);
            ArgumentCaptor<ServletResponse> received = ArgumentCaptor.forClass(ServletResponse.class);
            verify(chain).doFilter(sent.capture(), received.capture());
            assertSame(request, sent.getValue());
            assertSame(response, received.getValue());
        }

        @Test
        @DisplayName("the chain is invoked exactly once per request")
        void chainIsInvokedOnce() throws Exception {
            try (MockedStatic<MDC> ignored = mockMdc()) {
                initializer.doFilter(request, response, chain);
            }
            verify(chain, times(1)).doFilter(request, response);
        }

        @Test
        @DisplayName("a plain ServletRequest that is not an HttpServletRequest works too")
        void acceptsAnyServletRequest() throws Exception {
            recordChain();
            ServletRequest plain = mock(ServletRequest.class);
            try (MockedStatic<MDC> ignored = mockMdc()) {
                initializer.doFilter(plain, response, chain);
            }
            verify(chain).doFilter(plain, response);
        }

        @Test
        @DisplayName("the key written to the MDC is the REQ_ID constant")
        void usesTheRequestKeyConstant() throws Exception {
            assertEquals("REQ_ID", KEY_REQUEST_ID);
            recordChain();
            try (MockedStatic<MDC> mdc = mockMdc()) {
                initializer.doFilter(request, response, chain);
                mdc.verify(() -> MDC.put(eq("REQ_ID"), anyString()));
            }
        }

        @Test
        @DisplayName("the MDC key is removed unconditionally, even if the id was never published")
        void removalIsUnconditional() throws Exception {
            // The finally block always removes the key, so a request id set by an earlier
            // preprocessor is lost instead of being restored.
            recordChain();
            try (MockedStatic<MDC> mdc = mockMdc()) {
                initializer.doFilter(request, response, chain);
                mdc.verify(() -> MDC.remove(KEY_REQUEST_ID), times(1));
            }
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("is an OSGi Preprocessor, which is a Filter")
        void isAPreprocessorFilter() {
            assertTrue(Preprocessor.class.isAssignableFrom(RequestIdInitializer.class));
            assertTrue(Filter.class.isAssignableFrom(RequestIdInitializer.class));
        }

        @Test
        @DisplayName("keeps no per instance state, so a single instance serves every request")
        void hasNoInstanceFields() {
            for (Field field : RequestIdInitializer.class.getDeclaredFields()) {
                assertTrue(Modifier.isStatic(field.getModifiers()), field.getName() + " must be static");
            }
        }

        @Test
        @DisplayName("declares a public no-arg constructor for SCR")
        void publicNoArgConstructor() throws NoSuchMethodException {
            assertEquals(1, RequestIdInitializer.class.getDeclaredConstructors().length);
            assertEquals(0, RequestIdInitializer.class.getDeclaredConstructor().getParameterCount());
        }
    }
}
