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

import org.jboss.resteasy.spi.Registry;
import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Filter;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.util.tracker.ServiceTracker;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link CompositeServiceTracker}.
 *
 * <p>No OSGi framework is started: the {@link BundleContext} is mocked and the tracker's
 * {@code addingService}/{@code removedService} callbacks are invoked directly, exactly as the
 * framework would invoke them.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CompositeServiceTracker")
class CompositeServiceTrackerTest {

    @Mock
    private BundleContext bundleContext;

    @Mock
    private ResteasyProviderFactory providerFactory;

    @Mock
    private Registry registry;

    @BeforeEach
    void stubFilter() throws InvalidSyntaxException {
        Filter filter = mock(Filter.class);
        lenient().when(bundleContext.createFilter(anyString())).thenReturn(filter);
    }

    private CompositeServiceTracker<Object> newTracker() {
        return new CompositeServiceTracker<>(bundleContext, providerFactory, registry);
    }

    @SuppressWarnings("unchecked")
    private static ServiceReference<Object> reference(String providerName, String resourceName) {
        ServiceReference<Object> reference = mock(ServiceReference.class);
        lenient().when(reference.getProperty(ResteasyConstants.KEY_PROVIDER_NAME)).thenReturn(providerName);
        lenient().when(reference.getProperty(ResteasyConstants.KEY_RESOURCE_NAME)).thenReturn(resourceName);
        return reference;
    }

    @Nested
    @DisplayName("#CompositeServiceTracker(BundleContext, ResteasyProviderFactory, Registry)")
    class Construction {

        @Test
        @DisplayName("the tracker is opened on the composed JAX-RS whiteboard filter")
        void composesTheWhiteboardFilter() throws InvalidSyntaxException {
            newTracker();
            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(bundleContext).createFilter(captor.capture());
            assertEquals("(&(objectClass=*)(|(osgi.jaxrs.provider.name=*)(osgi.jaxrs.resource.name=*)))",
                    captor.getValue());
        }

        @Test
        @DisplayName("the tracker keeps the bundle context, factory and registry without touching them")
        void doesNotTouchCollaborators() throws InvalidSyntaxException {
            newTracker();
            verify(bundleContext, times(1)).createFilter(anyString());
            verify(providerFactory, never()).registerProviderInstance(any());
            verify(registry, never()).addSingletonResource(any());
        }

        @Test
        @DisplayName("a malformed whiteboard filter surfaces as IllegalArgumentException from OSGiUtil")
        void invalidFilterSyntax() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString()))
                    .thenThrow(new InvalidSyntaxException("bad", "unbalanced"));
            assertThrows(IllegalArgumentException.class, () -> newTracker());
        }
    }

    @Nested
    @DisplayName("#addingService(ServiceReference)")
    class AddingService {

        @Test
        @DisplayName("a provider service is registered with the provider factory and tracked")
        void registersProvider() {
            Object provider = new Object();
            ServiceReference<Object> reference = reference("MyProvider", null);
            when(bundleContext.getService(reference)).thenReturn(provider);
            assertSame(provider, newTracker().addingService(reference));
            verify(providerFactory).registerProviderInstance(provider);
            verify(bundleContext).getService(reference);
        }

        @Test
        @DisplayName("a resource service is registered as a singleton resource and tracked")
        void registersResource() {
            Object resource = new Object();
            ServiceReference<Object> reference = reference(null, "MyResource");
            when(bundleContext.getService(reference)).thenReturn(resource);
            assertSame(resource, newTracker().addingService(reference));
            verify(registry).addSingletonResource(resource);
        }

        @Test
        @DisplayName("providers win over resources when a service declares both whiteboard names")
        void providerBranchHasPriority() {
            Object service = new Object();
            ServiceReference<Object> reference = reference("MyProvider", "MyResource");
            when(bundleContext.getService(reference)).thenReturn(service);
            assertSame(service, newTracker().addingService(reference));
            verify(providerFactory).registerProviderInstance(service);
            verify(registry, never()).addSingletonResource(any());
        }

        @Test
        @DisplayName("an unrelated service is tracked untouched")
        void tracksUnrelatedService() {
            Object service = new Object();
            ServiceReference<Object> reference = reference(null, null);
            when(bundleContext.getService(reference)).thenReturn(service);
            assertSame(service, newTracker().addingService(reference));
            verify(providerFactory, never()).registerProviderInstance(any());
            verify(registry, never()).addSingletonResource(any());
        }

        @Test
        @DisplayName("a provider that cannot be obtained is not tracked")
        void nullProviderIsNotTracked() {
            ServiceReference<Object> reference = reference("MyProvider", null);
            assertNull(newTracker().addingService(reference));
            verify(providerFactory, never()).registerProviderInstance(any());
        }

        @Test
        @DisplayName("a resource that cannot be obtained is not tracked")
        void nullResourceIsNotTracked() {
            ServiceReference<Object> reference = reference(null, "MyResource");
            assertNull(newTracker().addingService(reference));
            verify(registry, never()).addSingletonResource(any());
        }

        @Test
        @DisplayName("a failing provider registration is swallowed, untracked and the service released")
        void providerFailureIsSwallowed() {
            Object provider = new Object();
            ServiceReference<Object> reference = reference("MyProvider", null);
            when(bundleContext.getService(reference)).thenReturn(provider);
            doThrow(new IllegalStateException("broken provider")).when(providerFactory)
                    .registerProviderInstance(provider);
            assertNull(newTracker().addingService(reference));
            verify(bundleContext).ungetService(reference);
        }

        @Test
        @DisplayName("a failing resource registration is swallowed, untracked and the service released")
        void resourceFailureIsSwallowed() {
            Object resource = new Object();
            ServiceReference<Object> reference = reference(null, "MyResource");
            when(bundleContext.getService(reference)).thenReturn(resource);
            doThrow(new RuntimeException("Ambiguous URI")).when(registry).addSingletonResource(resource);
            assertNull(newTracker().addingService(reference));
            verify(bundleContext).ungetService(reference);
        }

        @Test
        @DisplayName("the lock is always released, a second failing add does not deadlock")
        void lockIsReleasedAfterFailure() {
            Object provider = new Object();
            ServiceReference<Object> reference = reference("MyProvider", null);
            when(bundleContext.getService(reference)).thenReturn(provider);
            doThrow(new IllegalStateException("broken provider")).when(providerFactory)
                    .registerProviderInstance(provider);
            CompositeServiceTracker<Object> tracker = newTracker();
            assertNull(tracker.addingService(reference));
            assertNull(tracker.addingService(reference));
            verify(bundleContext, times(2)).ungetService(reference);
        }

        @Test
        @DisplayName("a non String whiteboard property is reported and the service released")
        void malformedPropertyIsSwallowed() {
            @SuppressWarnings("unchecked")
            ServiceReference<Object> reference = mock(ServiceReference.class);
            lenient().when(reference.getProperty(ResteasyConstants.KEY_RESOURCE_NAME)).thenReturn(42);
            Object service = new Object();
            when(bundleContext.getService(reference)).thenReturn(service);
            assertNull(newTracker().addingService(reference));
            verify(bundleContext).ungetService(reference);
        }
    }

    @Nested
    @DisplayName("#removedService(ServiceReference, Object)")
    class RemovingService {

        @Test
        @DisplayName("a provider is dropped from the factory and released")
        void removesProvider() {
            Object provider = new Object();
            Set<Object> instances = new HashSet<>(Collections.singletonList(provider));
            ServiceReference<Object> reference = reference("MyProvider", null);
            when(providerFactory.getProviderInstances()).thenReturn(instances);
            newTracker().removedService(reference, provider);
            assertFalse(instances.contains(provider));
            verify(bundleContext).ungetService(reference);
        }

        @Test
        @DisplayName("a resource's registrations are removed and it is released")
        void removesResource() {
            String resource = "resource-instance";
            ServiceReference<Object> reference = reference(null, "MyResource");
            newTracker().removedService(reference, resource);
            verify(registry).removeRegistrations(String.class);
            verify(bundleContext).ungetService(reference);
        }

        @Test
        @DisplayName("an unrelated service is only released")
        void removesUnrelatedService() {
            ServiceReference<Object> reference = reference(null, null);
            newTracker().removedService(reference, new Object());
            verify(registry, never()).removeRegistrations(any(Class.class));
            verify(bundleContext).ungetService(reference);
        }

        @Test
        @DisplayName("a failing provider removal is logged but the service is still released")
        void providerRemovalFailureIsSwallowed() {
            Object provider = new Object();
            ServiceReference<Object> reference = reference("MyProvider", null);
            when(providerFactory.getProviderInstances())
                    .thenReturn(Collections.unmodifiableSet(new HashSet<>(Collections.singletonList(provider))));
            newTracker().removedService(reference, provider);
            verify(bundleContext).ungetService(reference);
        }

        @Test
        @DisplayName("a failing resource removal is logged but the service is still released")
        void resourceRemovalFailureIsSwallowed() {
            ServiceReference<Object> reference = reference(null, "MyResource");
            doThrow(new IllegalStateException("locked")).when(registry).removeRegistrations(String.class);
            newTracker().removedService(reference, "resource-instance");
            verify(bundleContext).ungetService(reference);
        }

        @Test
        @DisplayName("removing a null resource is logged and swallowed")
        void nullResourceRemovalIsSwallowed() {
            ServiceReference<Object> reference = reference(null, "MyResource");
            newTracker().removedService(reference, null);
            verify(bundleContext).ungetService(reference);
        }
    }

    @Nested
    @DisplayName("#toString()")
    class StringRepresentation {

        @Test
        void hasAMeaningfulName() {
            assertEquals("CompositeServiceTracker for JAX-RS resources and providers", newTracker().toString());
        }

        @Test
        @DisplayName("it is still a ServiceTracker")
        void isAServiceTracker() {
            assertTrue(newTracker() instanceof ServiceTracker);
        }
    }
}
