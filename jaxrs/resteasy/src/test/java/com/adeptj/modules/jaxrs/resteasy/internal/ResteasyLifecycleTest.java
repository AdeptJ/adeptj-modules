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

import com.adeptj.modules.jaxrs.resteasy.contextresolver.JsonReaderFactoryContextResolver;
import com.adeptj.modules.jaxrs.resteasy.contextresolver.JsonWriterFactoryContextResolver;
import com.adeptj.modules.jaxrs.resteasy.contextresolver.JsonbContextResolver;
import com.adeptj.modules.jaxrs.resteasy.contextresolver.ValidatorContextResolver;
import com.adeptj.modules.jaxrs.resteasy.exceptionmapper.GenericExceptionMapper;
import com.adeptj.modules.jaxrs.resteasy.exceptionmapper.WebApplicationExceptionMapper;
import com.adeptj.modules.commons.validator.ValidatorService;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.executable.ExecutableType;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.container.DynamicFeature;
import org.jboss.resteasy.core.ResteasyContext;
import org.jboss.resteasy.plugins.interceptors.CorsFilter;
import org.jboss.resteasy.spi.Dispatcher;
import org.jboss.resteasy.spi.Registry;
import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.BundleContext;

import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ResteasyLifecycle}.
 *
 * <p>Neither RESTEasy nor an OSGi framework is started: the constructions of {@link ResteasyDispatcher} and
 * {@link CompositeServiceTracker} are intercepted while the component runs. The provider wiring itself is
 * verified against the real {@code initResteasyProviderFactory}, which is the only way to see what a real
 * bootstrap would register.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ResteasyLifecycle")
class ResteasyLifecycleTest {

    private static final String DEPLOYMENT_KEY = "org.jboss.resteasy.spi.ResteasyDeployment";

    @Mock
    private ValidatorService validatorService;

    @Mock
    private ValidatorFactory validatorFactory;

    @Mock
    private DynamicFeature jwtDynamicFeature;

    @Mock
    private BundleContext bundleContext;

    @Mock
    private ResteasyConfig config;

    @Mock
    private ServletConfig servletConfig;

    @Mock
    private ServletContext servletContext;

    @Mock
    private Dispatcher jaxRsDispatcher;

    @Mock
    private Registry registry;

    private ResteasyLifecycle lifecycle;

    @BeforeEach
    void createComponent() {
        lenient().when(servletConfig.getServletContext()).thenReturn(this.servletContext);
        lenient().when(this.jaxRsDispatcher.getRegistry()).thenReturn(this.registry);
        lenient().when(this.validatorService.getValidatorFactory()).thenReturn(this.validatorFactory);
        lenient().when(this.validatorService.isExecutableValidationEnabled()).thenReturn(true);
        lenient().when(this.validatorService.getDefaultValidatedExecutableTypes())
                .thenReturn(EnumSet.allOf(ExecutableType.class));
        lenient().when(this.config.cors_max_age()).thenReturn(1200);
        lenient().when(this.config.allow_credentials()).thenReturn(true);
        lenient().when(this.config.exposed_headers()).thenReturn(new String[]{"Content-Length", "Authorization"});
        lenient().when(this.config.allowed_methods()).thenReturn(new String[]{"GET", "POST", "DELETE"});
        lenient().when(this.config.allowed_headers()).thenReturn(new String[]{"Content-Type", "Accept"});
        lenient().when(this.config.allowed_origins())
                .thenReturn(new String[]{"https://adeptj.com", "http://localhost"});
        lenient().when(this.config.provider_skip_list())
                .thenReturn(new String[]{"org.jboss.resteasy.plugins.validation.ValidatorContextResolver"});
        lenient().when(this.config.send_exception_trace()).thenReturn(true);
        lenient().when(this.config.log_web_application_exception()).thenReturn(false);
        this.lifecycle = new ResteasyLifecycle(this.validatorService, this.jwtDynamicFeature,
                this.bundleContext, this.config);
    }

    @AfterEach
    void leaveNoResteasyContextBehind() {
        ResteasyContext.clearContextData();
    }

    /**
     * Everything the bootstrapped {@link ResteasyLifecycle} handed over to its collaborators.
     */
    private record Bootstrap(ResteasyDispatcher dispatcher, Object[] dispatcherArguments,
                             CompositeServiceTracker<?> tracker, Object[] trackerArguments,
                             ClassLoader contextClassLoader) {
    }

    /**
     * Bootstraps the lifecycle with the RESTEasy dispatcher and the service tracker replaced by mocks.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private Bootstrap bootstrap() throws ServletException {
        List<Object[]> dispatcherArguments = new ArrayList<>();
        List<ResteasyDispatcher> dispatchers = new ArrayList<>();
        List<ClassLoader> contextClassLoaders = new ArrayList<>();
        List<Object[]> trackerArguments = new ArrayList<>();
        try (MockedConstruction<ResteasyDispatcher> ignored = mockConstruction(ResteasyDispatcher.class,
                (mock, mockContext) -> {
                    dispatcherArguments.add(mockContext.arguments().toArray());
                    contextClassLoaders.add(Thread.currentThread().getContextClassLoader());
                    dispatchers.add(mock);
                    when(mock.getDispatcher()).thenReturn(this.jaxRsDispatcher);
                });
             MockedConstruction<CompositeServiceTracker> tracked = mockConstruction(CompositeServiceTracker.class,
                     (mock, mockContext) -> trackerArguments.add(mockContext.arguments().toArray()))) {
            this.lifecycle.start(this.servletConfig);
            int last = dispatchers.size() - 1;
            return new Bootstrap(dispatchers.get(last), dispatcherArguments.get(last),
                    (CompositeServiceTracker<?>) tracked.constructed()
                            .get(tracked.constructed().size() - 1),
                    trackerArguments.get(trackerArguments.size() - 1), contextClassLoaders.get(last));
        }
    }

    private ResteasyProviderFactory providerFactory() throws Exception {
        Method init = ResteasyLifecycle.class.getDeclaredMethod("initResteasyProviderFactory");
        init.setAccessible(true);
        try {
            return (ResteasyProviderFactory) init.invoke(this.lifecycle);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof Exception cause) {
                throw cause;
            }
            throw ex;
        }
    }

    private CorsFilter corsFilter() throws Exception {
        return providerFactory().getProviderInstances().stream()
                .filter(CorsFilter.class::isInstance).map(CorsFilter.class::cast).findFirst().orElseThrow();
    }

    @Nested
    @DisplayName("#start(ServletConfig)")
    class Start {

        @Test
        @DisplayName("the previous deployment attribute is cleared before bootstrapping")
        void clearsTheStaleDeploymentAttribute() throws ServletException {
            bootstrap();
            verify(servletContext).removeAttribute(DEPLOYMENT_KEY);
        }

        @Test
        @DisplayName("the dispatcher gets the servlet config and the provider factory, and is initialized")
        void createsAndInitializesTheDispatcher() throws ServletException {
            Bootstrap result = bootstrap();
            assertSame(servletConfig, result.dispatcherArguments()[0]);
            assertInstanceOf(ResteasyProviderFactoryAdapter.class, result.dispatcherArguments()[1]);
            verify(result.dispatcher()).init(servletConfig);
            assertSame(result.dispatcher(), lifecycle.getResteasyDispatcher());
        }

        @Test
        @DisplayName("the tracker is created for the bundle context, the factory and the RESTEasy registry")
        void opensTheCompositeServiceTracker() throws ServletException {
            Bootstrap result = bootstrap();
            assertEquals(3, result.trackerArguments().length);
            assertSame(bundleContext, result.trackerArguments()[0]);
            assertSame(result.dispatcherArguments()[1], result.trackerArguments()[1]);
            assertSame(registry, result.trackerArguments()[2]);
            verify(result.tracker()).open();
        }

        @Test
        @DisplayName("the registry is read from the dispatcher that was just bootstrapped")
        void readsTheRegistryFromTheBootstrappedDispatcher() throws ServletException {
            Bootstrap result = bootstrap();
            InOrder inOrder = inOrder(result.dispatcher(), jaxRsDispatcher);
            inOrder.verify(result.dispatcher()).init(servletConfig);
            inOrder.verify(result.dispatcher()).getDispatcher();
            inOrder.verify(jaxRsDispatcher).getRegistry();
        }

        @Test
        @DisplayName("RESTEasy boots under the bundle's own class loader, which is restored afterwards")
        void usesTheBundleClassLoader() throws ServletException {
            ClassLoader caller = Thread.currentThread().getContextClassLoader();
            Bootstrap result = bootstrap();
            assertSame(ResteasyLifecycle.class.getClassLoader(), result.contextClassLoader());
            assertSame(caller, Thread.currentThread().getContextClassLoader(), "the context loader is restored");
        }

        @Test
        @DisplayName("SUSPECTED BUG: starting twice is not guarded, a second runtime replaces the first")
        void startingTwiceBootstrapsAgain() throws ServletException {
            Bootstrap first = bootstrap();
            Bootstrap second = bootstrap();
            verify(second.dispatcher(), times(1)).init(servletConfig);
            assertSame(second.dispatcher(), lifecycle.getResteasyDispatcher(), "the first dispatcher is dropped");
            verify(first.dispatcher(), never()).destroy();
        }

        @Test
        @DisplayName("any bootstrap failure is wrapped in ResteasyBootstrapException")
        void wrapsBootstrapFailures() {
            IllegalStateException failure = new IllegalStateException("RESTEasy refused to initialize");
            try (MockedConstruction<ResteasyDispatcher> ignored = mockConstruction(ResteasyDispatcher.class,
                    (mock, mockContext) -> doThrow(failure).when(mock).init(servletConfig))) {
                ResteasyBootstrapException thrown =
                        assertThrows(ResteasyBootstrapException.class, () -> lifecycle.start(servletConfig));
                assertEquals("RESTEasy refused to initialize", thrown.getMessage());
                assertSame(failure, thrown.getCause());
                verify(servletContext).removeAttribute(DEPLOYMENT_KEY);
            }
        }

        @Test
        @DisplayName("the tracker is never opened when the bootstrap fails")
        void trackerIsNotOpenedOnFailure() {
            try (MockedConstruction<ResteasyDispatcher> ignored = mockConstruction(ResteasyDispatcher.class,
                    (mock, mockContext) -> {
                        throw new IllegalStateException("boom");
                    });
                 MockedConstruction<CompositeServiceTracker> tracker =
                         mockConstruction(CompositeServiceTracker.class)) {
                assertThrows(ResteasyBootstrapException.class, () -> lifecycle.start(servletConfig));
                assertEquals(0, tracker.constructed().size());
            }
        }

        @Test
        @DisplayName("the dispatcher stays null until a bootstrap succeeded")
        void dispatcherIsNullBeforeAndAfterAFailedStart() {
            assertNull(lifecycle.getResteasyDispatcher());
            try (MockedConstruction<ResteasyDispatcher> ignored = mockConstruction(ResteasyDispatcher.class,
                    (mock, mockContext) -> {
                        throw new IllegalStateException("boom");
                    })) {
                assertThrows(ResteasyBootstrapException.class, () -> lifecycle.start(servletConfig));
            }
            assertNull(lifecycle.getResteasyDispatcher());
        }

        @Test
        @DisplayName("a broken ServletConfig surfaces as ResteasyBootstrapException, never as a raw NPE")
        void brokenServletConfigIsWrapped() {
            when(servletConfig.getServletContext()).thenReturn(null);
            ResteasyBootstrapException thrown =
                    assertThrows(ResteasyBootstrapException.class, () -> lifecycle.start(servletConfig));
            assertInstanceOf(NullPointerException.class, thrown.getCause());
        }
    }

    @Nested
    @DisplayName("#stop(ServletConfig)")
    class Stop {

        private Bootstrap bootstrapped() throws ServletException {
            Bootstrap result = bootstrap();
            clearInvocations(servletContext, result.tracker(), result.dispatcher());
            return result;
        }

        @Test
        @DisplayName("the tracker is closed, the dispatcher destroyed, the attribute removed, in that order")
        void shutsDownInOrder() throws ServletException {
            Bootstrap result = bootstrapped();
            InOrder order = inOrder(result.tracker(), result.dispatcher(), servletContext);
            lifecycle.stop(servletConfig);
            order.verify(result.tracker()).close();
            order.verify(result.dispatcher()).destroy();
            order.verify(servletContext).removeAttribute(DEPLOYMENT_KEY);
        }

        @Test
        @DisplayName("tracker and dispatcher are touched exactly once per stop")
        void shutsDownOnce() throws ServletException {
            Bootstrap result = bootstrapped();
            lifecycle.stop(servletConfig);
            verify(result.tracker(), times(1)).close();
            verify(result.dispatcher(), times(1)).destroy();
        }

        @Test
        @DisplayName("SUSPECTED BUG: stopping before start fails with NullPointerException")
        void stopBeforeStartThrows() {
            assertThrows(NullPointerException.class, () -> lifecycle.stop(servletConfig));
        }

        @Test
        @DisplayName("a tracker that cannot be closed does not prevent the shutdown")
        void trackerFailureIsSwallowed() throws ServletException {
            Bootstrap result = bootstrapped();
            doThrow(new IllegalStateException("tracker broken")).when(result.tracker()).close();
            lifecycle.stop(servletConfig);
            verify(result.dispatcher()).destroy();
            verify(servletContext).removeAttribute(DEPLOYMENT_KEY);
        }

        @Test
        @DisplayName("a dispatcher that cannot be destroyed aborts the shutdown and leaves the attribute behind")
        void dispatcherFailurePropagates() throws ServletException {
            Bootstrap result = bootstrapped();
            doThrow(new IllegalStateException("already stopped")).when(result.dispatcher()).destroy();
            assertThrows(IllegalStateException.class, () -> lifecycle.stop(servletConfig));
            verify(servletContext, never()).removeAttribute(DEPLOYMENT_KEY);
        }

        @Test
        @DisplayName("a null ServletConfig fails on the last step only, the runtime is already down")
        void nullServletConfigThrows() throws ServletException {
            Bootstrap result = bootstrapped();
            assertThrows(NullPointerException.class, () -> lifecycle.stop(null));
            verify(result.tracker()).close();
            verify(result.dispatcher()).destroy();
        }
    }

    @Nested
    @DisplayName("#initResteasyProviderFactory()")
    class ProviderFactory {

        @Test
        @DisplayName("seven built in providers plus the injected DynamicFeature are registered")
        void registersEveryProvider() throws Exception {
            Set<Object> instances = providerFactory().getProviderInstances();
            assertEquals(8, instances.size(), instances.toString());
            assertTrue(instances.contains(jwtDynamicFeature));
            assertTrue(instances.stream().anyMatch(CorsFilter.class::isInstance));
            assertTrue(instances.stream().anyMatch(GenericExceptionMapper.class::isInstance));
            assertTrue(instances.stream().anyMatch(WebApplicationExceptionMapper.class::isInstance));
            assertTrue(instances.stream().anyMatch(ValidatorContextResolver.class::isInstance));
            assertTrue(instances.stream().anyMatch(JsonbContextResolver.class::isInstance));
            assertTrue(instances.stream().anyMatch(JsonReaderFactoryContextResolver.class::isInstance));
            assertTrue(instances.stream().anyMatch(JsonWriterFactoryContextResolver.class::isInstance));
        }

        @Test
        @DisplayName("the factory is the adapter which honours the provider skip list")
        void isTheSkippingAdapter() throws Exception {
            assertInstanceOf(ResteasyProviderFactoryAdapter.class, providerFactory());
        }

        @Test
        @DisplayName("the CORS settings are taken from the configuration verbatim")
        void configuresTheCorsFilter() throws Exception {
            CorsFilter corsFilter = corsFilter();
            assertEquals(1200, corsFilter.getCorsMaxAge());
            assertEquals("Content-Length,Authorization", corsFilter.getExposedHeaders());
            assertEquals("GET,POST,DELETE", corsFilter.getAllowedMethods());
            assertEquals("Content-Type,Accept", corsFilter.getAllowedHeaders());
            assertEquals(List.of("https://adeptj.com", "http://localhost"),
                    List.copyOf(corsFilter.getAllowedOrigins()));
        }

        @Test
        @DisplayName("credentials are allowed only when the configuration says so")
        void configuresAllowCredentials() throws Exception {
            assertTrue(corsFilter().isAllowCredentials());
            when(config.allow_credentials()).thenReturn(false);
            assertFalse(corsFilter().isAllowCredentials());
        }

        @ParameterizedTest(name = "corsMaxAge={0} is used as is")
        @CsvSource({"0", "-1", "86400"})
        void corsMaxAgeIsNotValidated(int maxAge) throws Exception {
            when(config.cors_max_age()).thenReturn(maxAge);
            assertEquals(maxAge, corsFilter().getCorsMaxAge());
        }

        @Test
        @DisplayName("an empty allowed origin list leaves the CORS filter without any origin")
        void emptyAllowedOrigins() throws Exception {
            when(config.allowed_origins()).thenReturn(new String[0]);
            assertTrue(corsFilter().getAllowedOrigins().isEmpty());
        }

        @Test
        @DisplayName("a null CORS header list fails with NullPointerException, the config is not validated")
        void nullHeaderListFails() {
            when(config.allowed_headers()).thenReturn(null);
            assertThrows(NullPointerException.class, ResteasyLifecycleTest.this::providerFactory);
        }

        @Test
        @DisplayName("the exception mapper flags are read from the configuration")
        void configuresTheExceptionMappers() throws Exception {
            Set<Object> instances = providerFactory().getProviderInstances();
            GenericExceptionMapper generic = instances.stream()
                    .filter(GenericExceptionMapper.class::isInstance).map(GenericExceptionMapper.class::cast)
                    .findFirst().orElseThrow();
            WebApplicationExceptionMapper web = instances.stream()
                    .filter(WebApplicationExceptionMapper.class::isInstance)
                    .map(WebApplicationExceptionMapper.class::cast).findFirst().orElseThrow();
            verify(config).send_exception_trace();
            verify(config).log_web_application_exception();
            assertEquals(500, generic.toResponse(new RuntimeException("boom")).getStatus());
            assertEquals(404, web.toResponse(new NotFoundException()).getStatus());
        }

        @Test
        @DisplayName("the injected ValidatorService is the one behind the validator context resolver")
        void usesTheInjectedValidatorService() throws Exception {
            providerFactory();
            verify(validatorService).getValidatorFactory();
            verify(validatorService).isExecutableValidationEnabled();
            verify(validatorService).getDefaultValidatedExecutableTypes();
        }

        @Test
        @DisplayName("a brand new factory is bootstrapped for every call, providers are never reused")
        void buildsAFreshFactoryEveryTime() throws Exception {
            ResteasyProviderFactory first = providerFactory();
            ResteasyProviderFactory second = providerFactory();
            assertNotSame(first, second);
            assertEquals(first.getProviderInstances().size(), second.getProviderInstances().size());
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("one public constructor takes the four activation objects")
        void singleConstructor() throws NoSuchMethodException {
            Constructor<?> expected = ResteasyLifecycle.class.getConstructor(ValidatorService.class,
                    DynamicFeature.class, BundleContext.class, ResteasyConfig.class);
            assertArrayEquals(new Constructor<?>[]{expected}, ResteasyLifecycle.class.getConstructors());
        }

        @Test
        @DisplayName("start, stop and getResteasyDispatcher are the public API")
        void publicApi() throws NoSuchMethodException {
            assertSame(void.class, ResteasyLifecycle.class.getMethod("start", ServletConfig.class).getReturnType());
            assertSame(void.class, ResteasyLifecycle.class.getMethod("stop", ServletConfig.class).getReturnType());
            assertSame(ResteasyDispatcher.class,
                    ResteasyLifecycle.class.getMethod("getResteasyDispatcher").getReturnType());
        }

        @Test
        @DisplayName("the DS and metatype annotations are CLASS retained, bnd only")
        void annotationsAreBuildTimeOnly() {
            assertArrayEquals(new Annotation[0], ResteasyLifecycle.class.getAnnotations());
        }

        @Test
        @DisplayName("the bootstrap and the provider wiring are implementation details")
        void helpersArePrivate() {
            List<Method> helpers = Arrays.stream(ResteasyLifecycle.class.getDeclaredMethods())
                    .filter(method -> method.getName().startsWith("init") || method.getName().equals("doStart"))
                    .toList();
            assertEquals(3, helpers.size(), helpers.toString());
            assertTrue(helpers.stream().allMatch(method -> Modifier.isPrivate(method.getModifiers())));
        }

        @Test
        @DisplayName("nothing happens before start, the component only holds the injected references")
        void holdingReferencesOnly() {
            assertNull(lifecycle.getResteasyDispatcher());
            verify(validatorService, never()).getValidatorFactory();
            verify(config, never()).provider_skip_list();
        }
    }
}
