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

import jakarta.servlet.Servlet;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletAsyncSupported;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletName;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardServletPattern;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ResteasyProxyServlet}.
 *
 * <p>{@link ResteasyLifecycle} is mocked, so no RESTEasy runtime and no OSGi framework is involved.
 * Note that {@code GenericServlet.init(ServletConfig)} stores the configuration and then calls the
 * no-arg {@code init()}, which is the method under test.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ResteasyProxyServlet")
class ResteasyProxyServletTest {

    @Mock
    private ResteasyLifecycle resteasyLifecycle;

    @Mock
    private ServletConfig servletConfig;

    @Mock
    private ResteasyDispatcher resteasyDispatcher;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    private ResteasyProxyServlet servlet;

    @BeforeEach
    void createServlet() {
        this.servlet = new ResteasyProxyServlet(this.resteasyLifecycle);
    }

    @Nested
    @DisplayName("#init()")
    class Init {

        @Test
        @DisplayName("the RESTEasy bootstrap is delegated to ResteasyLifecycle with the servlet config")
        void delegatesBootstrap() throws ServletException {
            servlet.init(servletConfig);
            verify(resteasyLifecycle).start(servletConfig);
        }

        @Test
        @DisplayName("nothing happens until the servlet is initialized")
        void nothingHappensBeforeInit() {
            verifyNoInteractions(resteasyLifecycle);
        }

        @Test
        @DisplayName("the servlet is constructed once per component instance, DS constructor injection")
        void constructorIsTheDeclarativeServicesActivator() throws NoSuchMethodException {
            Constructor<?> constructor = ResteasyProxyServlet.class.getConstructor(ResteasyLifecycle.class);
            assertArrayEquals(new Class<?>[]{ResteasyLifecycle.class}, constructor.getParameterTypes());
            assertEquals(Modifier.PUBLIC, constructor.getModifiers() & Modifier.PUBLIC);
            // @Activate and @Reference are CLASS retained, so they are consumed by bnd at build time
            assertArrayEquals(new Object[0], constructor.getParameterAnnotations()[0]);
        }

        @Test
        @DisplayName("a bootstrap failure stops the runtime again and is wrapped in ServletException")
        void bootstrapFailureIsWrapped() throws ServletException {
            ResteasyBootstrapException failure =
                    new ResteasyBootstrapException("boom", new IllegalStateException("root"));
            doThrow(failure).when(resteasyLifecycle).start(servletConfig);
            ServletException thrown = assertThrows(ServletException.class, () -> servlet.init(servletConfig));
            assertSame(failure, thrown.getCause());
            assertSame(failure.getCause(), thrown.getCause().getCause());
            verify(resteasyLifecycle).stop(servletConfig);
        }

        @Test
        @DisplayName("any other failure is propagated untouched, only ResteasyBootstrapException is handled")
        void otherFailuresAreNotCleanedUp() throws ServletException {
            IllegalStateException failure = new IllegalStateException("unexpected");
            doThrow(failure).when(resteasyLifecycle).start(servletConfig);
            assertSame(failure, assertThrows(IllegalStateException.class, () -> servlet.init(servletConfig)));
            verify(resteasyLifecycle, never()).stop(servletConfig);
        }

        @Test
        @DisplayName("the no-arg init used by the whiteboard reads the config stored by init(ServletConfig)")
        void initSeesTheStoredConfig() throws ServletException {
            servlet.init(servletConfig);
            assertSame(servletConfig, servlet.getServletConfig());
        }
    }

    @Nested
    @DisplayName("#service(HttpServletRequest, HttpServletResponse)")
    class Service {

        @Test
        @DisplayName("requests are dispatched to the RESTEasy dispatcher")
        void dispatchesToTheResteasyDispatcher() throws IOException {
            when(resteasyLifecycle.getResteasyDispatcher()).thenReturn(resteasyDispatcher);
            servlet.service(request, response);
            verify(resteasyDispatcher).service(request, response);
        }

        @Test
        @DisplayName("the very same request and response instances reach the dispatcher")
        void passesTheSameInstances() throws IOException {
            ResteasyDispatcher capturing = mock(ResteasyDispatcher.class);
            when(resteasyLifecycle.getResteasyDispatcher()).thenReturn(capturing);
            servlet.service(request, response);
            verify(capturing).service(request, response);
        }

        @Test
        @DisplayName("SUSPECTED BUG: serving before the runtime is booted fails with NullPointerException")
        void servingBeforeBootstrapThrows() {
            assertThrows(NullPointerException.class, () -> servlet.service(request, response));
        }

        @Test
        @DisplayName("an IOException from the dispatcher is propagated untouched")
        void ioExceptionPropagates() throws IOException {
            when(resteasyLifecycle.getResteasyDispatcher()).thenReturn(resteasyDispatcher);
            IOException failure = new IOException("broken pipe");
            doThrow(failure).when(resteasyDispatcher).service(request, response);
            assertSame(failure, assertThrows(IOException.class, () -> servlet.service(request, response)));
        }

        @Test
        @DisplayName("no ServletException is declared, RESTEasy failures surface as unchecked exceptions")
        void declaresNoServletException() throws NoSuchMethodException {
            Method service = ResteasyProxyServlet.class
                    .getMethod("service", HttpServletRequest.class, HttpServletResponse.class);
            assertArrayEquals(new Class<?>[]{IOException.class}, service.getExceptionTypes());
            assertTrue(Modifier.isPublic(service.getModifiers()),
                    "the servlet widens HttpServlet's protected service to public");
        }

        @Test
        @DisplayName("the dispatcher is looked up again for every single request")
        void dispatcherIsLookedUpPerRequest() throws IOException {
            when(resteasyLifecycle.getResteasyDispatcher()).thenReturn(resteasyDispatcher);
            servlet.service(request, response);
            servlet.service(request, response);
            verify(resteasyLifecycle, times(2)).getResteasyDispatcher();
        }
    }

    @Nested
    @DisplayName("#destroy()")
    class Destroy {

        @Test
        @DisplayName("shutdown is delegated with the servlet config")
        void delegatesShutdown() throws ServletException {
            servlet.init(servletConfig);
            servlet.destroy();
            verify(resteasyLifecycle).stop(servletConfig);
        }

        @Test
        @DisplayName("destroy without init passes a null servlet config")
        void destroyWithoutInit() {
            assertDoesNotThrow(servlet::destroy);
            verify(resteasyLifecycle).stop(null);
        }

        @Test
        @DisplayName("destroy is not idempotent, every call shuts the runtime down again")
        void destroyIsRepeatable() throws ServletException {
            servlet.init(servletConfig);
            servlet.destroy();
            servlet.destroy();
            verify(resteasyLifecycle, times(2)).stop(servletConfig);
        }

        @Test
        @DisplayName("a lifecycle failure during destroy is left unchecked for the container")
        void destroyFailurePropagates() {
            doThrow(new IllegalStateException("already stopped")).when(resteasyLifecycle).stop(null);
            assertThrows(IllegalStateException.class, servlet::destroy);
        }
    }

    @Nested
    @DisplayName("declarative services and whiteboard annotations")
    class Annotations {

        @Test
        @DisplayName("every OSGi annotation used by the servlet is CLASS retained, bnd only")
        void whiteboardAnnotationsAreBuildTimeOnly() {
            assertArrayEquals(new Annotation[0], ResteasyProxyServlet.class.getAnnotations());
            for (Class<?> annotation : new Class<?>[]{ResteasyServletInitParameters.class,
                    HttpWhiteboardServletName.class, HttpWhiteboardServletPattern.class,
                    HttpWhiteboardServletAsyncSupported.class, Activate.class, Reference.class}) {
                assertEquals(RetentionPolicy.CLASS, annotation.getAnnotation(Retention.class).value(),
                        annotation.getName());
            }
            assertNull(ResteasyProxyServlet.class.getAnnotation(ResteasyServletInitParameters.class));
        }

        @Test
        @DisplayName("it is an asynchronous Servlet, named and mapped by the shared constants")
        void servletNameAndPattern() {
            assertEquals("AdeptJ RESTEasy ProxyServlet", ResteasyConstants.RESTEASY_PROXY_SERVLET_NAME);
            assertEquals("/", ResteasyConstants.RESTEASY_DISPATCHER_SERVLET_PATH);
            assertTrue(Servlet.class.isAssignableFrom(ResteasyProxyServlet.class));
            assertEquals(HttpServlet.class, ResteasyProxyServlet.class.getSuperclass());
        }

        @Test
        @DisplayName("the servlet holds the lifecycle in a serializable friendly transient field")
        void lifecycleFieldIsTransient() throws NoSuchFieldException {
            assertTrue(Modifier.isTransient(ResteasyProxyServlet.class.getDeclaredField("resteasyLifecycle")
                    .getModifiers()));
            assertTrue(Modifier.isFinal(ResteasyProxyServlet.class.getDeclaredField("resteasyLifecycle")
                    .getModifiers()));
        }
    }

    @Test
    @DisplayName("a null ResteasyLifecycle is accepted by the constructor and fails on first use")
    void nullLifecycleFailsOnFirstUse() {
        ResteasyProxyServlet withoutLifecycle = new ResteasyProxyServlet(null);
        assertNull(servlet.getServletConfig());
        assertThrows(NullPointerException.class, withoutLifecycle::destroy);
    }
}
