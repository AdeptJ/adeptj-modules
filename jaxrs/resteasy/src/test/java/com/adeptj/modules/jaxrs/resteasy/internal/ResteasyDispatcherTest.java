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

package com.adeptj.modules.jaxrs.resteasy.internal;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jboss.resteasy.core.ResteasyContext;
import org.jboss.resteasy.plugins.server.servlet.HttpServlet30Dispatcher;
import org.jboss.resteasy.plugins.server.servlet.ServletBootstrap;
import org.jboss.resteasy.plugins.server.servlet.ServletContainerDispatcher;
import org.jboss.resteasy.spi.ResteasyDeployment;
import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ResteasyDispatcher}.
 *
 * <p>Nothing is really booted: RESTEasy's {@link ServletBootstrap} and {@link ServletContainerDispatcher}
 * constructions are intercepted, so only the collaboration of {@link ResteasyDispatcher} is verified.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ResteasyDispatcher")
class ResteasyDispatcherTest {

    private static final String DEPLOYMENT_KEY = "org.jboss.resteasy.spi.ResteasyDeployment";

    @Mock
    private ServletConfig servletConfig;

    @Mock
    private ServletContext servletContext;

    @Mock
    private ResteasyDeployment deployment;

    @Mock
    private ResteasyProviderFactory providerFactory;

    @Mock
    private ServletContainerDispatcher servletContainerDispatcher;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @BeforeEach
    void servletContextIsAvailable() {
        lenient().when(servletConfig.getServletContext()).thenReturn(servletContext);
    }

    @AfterEach
    void clearResteasyContext() {
        ResteasyContext.clearContextData();
    }

    private MockedConstruction<ServletBootstrap> bootstrapConstruction() {
        return mockConstruction(ServletBootstrap.class,
                (mock, context) -> when(mock.createDeployment()).thenReturn(this.deployment));
    }

    private ResteasyDispatcher newDispatcher() {
        try (MockedConstruction<ServletBootstrap> ignored = bootstrapConstruction()) {
            return new ResteasyDispatcher(this.servletConfig, this.providerFactory);
        }
    }

    /**
     * Publishes the mocked RESTEasy dispatcher in the servlet dispatcher, the way {@code init} does it.
     */
    private void injectResteasyDispatcher(ResteasyDispatcher dispatcher) throws Exception {
        Field field = dispatcher.getClass().getSuperclass().getSuperclass()
                .getDeclaredField("servletContainerDispatcher");
        field.setAccessible(true);
        field.set(dispatcher, this.servletContainerDispatcher);
    }

    @Nested
    @DisplayName("#ResteasyDispatcher(ServletConfig, ResteasyProviderFactory)")
    class Construction {

        @Test
        @DisplayName("the deployment is created, handed the provider factory and started")
        void startsTheDeployment() {
            try (MockedConstruction<ServletBootstrap> bootstrap = bootstrapConstruction()) {
                new ResteasyDispatcher(servletConfig, providerFactory);
                assertEquals(1, bootstrap.constructed().size());
                verify(deployment).setProviderFactory(providerFactory);
                verify(deployment).start();
            }
        }

        @Test
        @DisplayName("the deployment is published in the ServletContext after it is started")
        void publishesTheDeploymentInTheServletContext() {
            try (MockedConstruction<ServletBootstrap> ignored = bootstrapConstruction()) {
                new ResteasyDispatcher(servletConfig, providerFactory);
                var order = inOrder(deployment, servletContext);
                order.verify(deployment).setProviderFactory(providerFactory);
                order.verify(deployment).start();
                order.verify(servletContext).setAttribute(DEPLOYMENT_KEY, deployment);
            }
        }

        @Test
        @DisplayName("the ServletConfig is pushed into ResteasyContext for RESTEasy's ServletConfigSource")
        void publishesTheServletConfigInResteasyContext() {
            assertNull(ResteasyContext.getContextData(ServletConfig.class));
            try (MockedConstruction<ServletBootstrap> ignored = bootstrapConstruction()) {
                new ResteasyDispatcher(servletConfig, providerFactory);
                assertSame(servletConfig, ResteasyContext.getContextData(ServletConfig.class));
            }
        }

        @Test
        @DisplayName("the deployment is created from the very ServletConfig instance")
        void bootstrapReceivesTheServletConfig() {
            List<Object> bootstrapArguments = new ArrayList<>();
            try (MockedConstruction<ServletBootstrap> ignored = mockConstruction(ServletBootstrap.class,
                    (mock, context) -> {
                        bootstrapArguments.addAll(context.arguments());
                        when(mock.createDeployment()).thenReturn(deployment);
                    })) {
                new ResteasyDispatcher(servletConfig, providerFactory);
                assertEquals(1, bootstrapArguments.size());
                assertSame(servletConfig, bootstrapArguments.get(0));
            }
        }

        @Test
        @DisplayName("it really extends RESTEasy's HttpServlet30Dispatcher")
        void extendsTheResteasyDispatcher() {
            assertEquals(HttpServlet30Dispatcher.class, ResteasyDispatcher.class.getSuperclass());
            assertNotNull(newDispatcher());
        }

        @Test
        @DisplayName("a deployment that cannot be created fails with NullPointerException")
        void nullDeploymentFailsWithNPE() {
            try (MockedConstruction<ServletBootstrap> ignored = mockConstruction(ServletBootstrap.class)) {
                assertThrows(NullPointerException.class,
                        () -> new ResteasyDispatcher(servletConfig, providerFactory));
                verify(servletContext, never()).setAttribute(eq(DEPLOYMENT_KEY), any());
            }
        }

        @Test
        @DisplayName("a failing deployment start is propagated and nothing is published")
        void failingStartPropagates() {
            try (MockedConstruction<ServletBootstrap> ignored = bootstrapConstruction()) {
                IllegalStateException failure = new IllegalStateException("cannot start");
                doThrow(failure).when(deployment).start();
                assertSame(failure, assertThrows(IllegalStateException.class,
                        () -> new ResteasyDispatcher(servletConfig, providerFactory)));
                verify(servletContext, never()).setAttribute(DEPLOYMENT_KEY, deployment);
            }
        }
    }

    @Nested
    @DisplayName("#init(ServletConfig)")
    class Init {

        @Test
        @DisplayName("RESTEasy bootstraps and the deployment attribute is removed again")
        void removesTheDeploymentAttributeAfterBootstrapping() throws ServletException {
            try (MockedConstruction<ServletBootstrap> ignored = bootstrapConstruction();
                 MockedConstruction<ServletContainerDispatcher> container =
                         mockConstruction(ServletContainerDispatcher.class)) {
                ResteasyDispatcher dispatcher = new ResteasyDispatcher(servletConfig, providerFactory);
                dispatcher.init(servletConfig);
                assertEquals(1, container.constructed().size(), "RESTEasy created its own dispatcher");
                assertSame(servletConfig, dispatcher.getServletConfig());
                verify(servletContext).removeAttribute(DEPLOYMENT_KEY);
            }
        }

        @Test
        @DisplayName("SUSPECTED BUG: the deployment attribute is left behind when RESTEasy fails to initialize")
        void attributeSurvivesAFailedInitialization() throws ServletException {
            try (MockedConstruction<ServletBootstrap> ignored = bootstrapConstruction();
                 MockedConstruction<ServletContainerDispatcher> container =
                         mockConstruction(ServletContainerDispatcher.class, (mock, mockContext) ->
                                 doThrow(new ServletException("bootstrap failed")).when(mock)
                                         .init(any(ServletContext.class), any(), any(), any()))) {
                ResteasyDispatcher dispatcher = new ResteasyDispatcher(servletConfig, providerFactory);
                assertThrows(ServletException.class, () -> dispatcher.init(servletConfig));
                verify(servletContext, never()).removeAttribute(DEPLOYMENT_KEY);
            }
        }

        @Test
        @DisplayName("the RESTEasy dispatcher becomes reachable only after init")
        void dispatcherIsAvailableAfterInit() throws Exception {
            org.jboss.resteasy.spi.Dispatcher jaxRsDispatcher = mock(org.jboss.resteasy.spi.Dispatcher.class);
            try (MockedConstruction<ServletBootstrap> ignored = bootstrapConstruction();
                 MockedConstruction<ServletContainerDispatcher> container =
                         mockConstruction(ServletContainerDispatcher.class,
                                 (mock, mockContext) -> when(mock.getDispatcher()).thenReturn(jaxRsDispatcher))) {
                ResteasyDispatcher dispatcher = new ResteasyDispatcher(servletConfig, providerFactory);
                assertThrows(NullPointerException.class, dispatcher::getDispatcher);
                dispatcher.init(servletConfig);
                assertSame(jaxRsDispatcher, dispatcher.getDispatcher(), "RESTEasy's Dispatcher is in place");
                assertEquals(1, container.constructed().size());
            }
        }
    }

    @Nested
    @DisplayName("#service(HttpServletRequest, HttpServletResponse)")
    class Service {

        @ParameterizedTest(name = "a {0} request is dispatched as {0}")
        @CsvSource({"GET", "POST", "PUT", "DELETE", "HEAD", "OPTIONS", "PATCH", "TRACE"})
        @DisplayName("the request method is handed to RESTEasy, everything else is passed through")
        void delegatesUsingTheRequestMethod(String method) throws Exception {
            ResteasyDispatcher dispatcher = newDispatcher();
            injectResteasyDispatcher(dispatcher);
            when(request.getMethod()).thenReturn(method);
            dispatcher.service(request, response);
            verify(servletContainerDispatcher).service(method, request, response, true);
        }

        @Test
        @DisplayName("the method is read from the request again for every call")
        void readsTheMethodFromTheRequestEveryTime() throws Exception {
            ResteasyDispatcher dispatcher = newDispatcher();
            injectResteasyDispatcher(dispatcher);
            when(request.getMethod()).thenReturn("GET", "DELETE");
            dispatcher.service(request, response);
            dispatcher.service(request, response);
            verify(servletContainerDispatcher).service("GET", request, response, true);
            verify(servletContainerDispatcher).service("DELETE", request, response, true);
        }

        @Test
        @DisplayName("an IOException raised by RESTEasy is propagated untouched")
        void ioExceptionPropagates() throws Exception {
            ResteasyDispatcher dispatcher = newDispatcher();
            injectResteasyDispatcher(dispatcher);
            when(request.getMethod()).thenReturn("GET");
            IOException failure = new IOException("client aborted");
            doThrow(failure).when(servletContainerDispatcher).service(anyString(), any(), any(), anyBoolean());
            assertSame(failure, assertThrows(IOException.class, () -> dispatcher.service(request, response)));
        }

        @Test
        @DisplayName("SUSPECTED BUG: serving before RESTEasy is initialized throws NullPointerException")
        void servingBeforeInitThrows() {
            ResteasyDispatcher dispatcher = newDispatcher();
            when(request.getMethod()).thenReturn("GET");
            assertThrows(NullPointerException.class, () -> dispatcher.service(request, response));
        }

        @Test
        @DisplayName("the http specific entry point is an override of the RESTEasy one")
        void serviceSignature() throws NoSuchMethodException {
            var service = ResteasyDispatcher.class
                    .getDeclaredMethod("service", HttpServletRequest.class, HttpServletResponse.class);
            assertSame(IOException.class, service.getExceptionTypes()[0]);
            assertNotNull(HttpServlet30Dispatcher.class.getMethod("service", String.class,
                    HttpServletRequest.class, HttpServletResponse.class));
        }
    }

    @Nested
    @DisplayName("#destroy()")
    class Destroy {

        @Test
        void stopsTheDeployment() {
            newDispatcher().destroy();
            verify(deployment).stop();
        }

        @Test
        @DisplayName("every destroy stops the deployment again, it is not idempotent")
        void isNotIdempotent() {
            ResteasyDispatcher dispatcher = newDispatcher();
            dispatcher.destroy();
            dispatcher.destroy();
            verify(deployment, times(2)).stop();
        }

        @Test
        @DisplayName("the deployment is held in a final transient field")
        void deploymentFieldIsFinalAndNotNull() throws Exception {
            Field field = ResteasyDispatcher.class.getDeclaredField("deployment");
            assertTrue(Modifier.isFinal(field.getModifiers()));
            assertTrue(Modifier.isTransient(field.getModifiers()));
            ResteasyDispatcher dispatcher = newDispatcher();
            field.setAccessible(true);
            assertSame(deployment, field.get(dispatcher));
        }

        @Test
        @DisplayName("a deployment that fails to stop propagates the failure")
        void failingStopPropagates() {
            ResteasyDispatcher dispatcher = newDispatcher();
            doThrow(new IllegalStateException("already stopped")).when(deployment).stop();
            assertThrows(IllegalStateException.class, dispatcher::destroy);
        }

        @Test
        @DisplayName("destroy leaves the ServletContext alone")
        void doesNotTouchTheServletContext() {
            ResteasyDispatcher dispatcher = newDispatcher();
            clearInvocations(servletContext);
            dispatcher.destroy();
            verify(servletContext, never()).removeAttribute(DEPLOYMENT_KEY);
            verify(servletContext, never()).setAttribute(anyString(), any());
        }
    }

    @Test
    @DisplayName("RESTEasy's dispatcher is reachable through the inherited accessor")
    void inheritedDispatcherAccessorIsUsedByTheLifecycle() throws Exception {
        ResteasyDispatcher dispatcher = newDispatcher();
        injectResteasyDispatcher(dispatcher);
        org.jboss.resteasy.spi.Dispatcher jaxRsDispatcher = mock(org.jboss.resteasy.spi.Dispatcher.class);
        when(servletContainerDispatcher.getDispatcher()).thenReturn(jaxRsDispatcher);
        assertSame(jaxRsDispatcher, dispatcher.getDispatcher());
    }
}
