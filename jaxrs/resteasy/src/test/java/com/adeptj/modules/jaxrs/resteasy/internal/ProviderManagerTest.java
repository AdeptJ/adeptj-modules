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

import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.ServiceReference;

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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ProviderManager}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProviderManager")
class ProviderManagerTest {

    @Mock
    private ResteasyProviderFactory providerFactory;

    @SuppressWarnings("unchecked")
    private static ServiceReference<Object> reference(String providerName) {
        ServiceReference<Object> reference = mock(ServiceReference.class);
        // the name is only read on the logging paths, so the stubbing must stay lenient
        lenient().when(reference.getProperty(ResteasyConstants.KEY_PROVIDER_NAME)).thenReturn(providerName);
        return reference;
    }

    @Nested
    @DisplayName("#addProvider(ServiceReference, Object)")
    class AddProvider {

        @Test
        @DisplayName("the provider instance is registered with the factory and handed back for tracking")
        void registersAndReturnsTheInstance() {
            Object provider = new Object() {
            };
            ProviderManager<Object> manager = new ProviderManager<>(providerFactory);
            assertSame(provider, manager.addProvider(reference("MyProvider"), provider));
            verify(providerFactory).registerProviderInstance(provider);
        }

        @Test
        @DisplayName("a null service is not registered and is not tracked")
        void nullProviderIsNotRegistered() {
            ProviderManager<Object> manager = new ProviderManager<>(providerFactory);
            assertNull(manager.addProvider(reference("MyProvider"), null));
            verify(providerFactory, never()).registerProviderInstance(any());
        }

        @Test
        @DisplayName("the provider name property is what gets logged for a null service")
        void logsTheProviderName() {
            ServiceReference<Object> reference = reference("MyProvider");
            new ProviderManager<>(providerFactory).addProvider(reference, null);
            verify(reference).getProperty(ResteasyConstants.KEY_PROVIDER_NAME);
        }

        @Test
        @DisplayName("a failing registration propagates, the tracker is the one which swallows it")
        void registrationFailurePropagates() {
            Object provider = new Object();
            doThrow(new IllegalStateException("provider broken")).when(providerFactory)
                    .registerProviderInstance(provider);
            ProviderManager<Object> manager = new ProviderManager<>(providerFactory);
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> manager.addProvider(reference("MyProvider"), provider));
            assertEquals("provider broken", thrown.getMessage());
        }

        @ParameterizedTest(name = "provider name [{0}] is still registered")
        @CsvSource(delimiter = '|', nullValues = {"<null>"}, value = {
                "MyProvider",
                "<null>",
                "'   '",
                "com.adeptj.modules.jaxrs.resteasy.MyProvider"
        })
        void registrationDoesNotDependOnTheNameProperty(String providerName) {
            Object provider = new Object();
            assertSame(provider, new ProviderManager<>(providerFactory).addProvider(reference(providerName), provider));
            verify(providerFactory).registerProviderInstance(provider);
        }
    }

    @Nested
    @DisplayName("#removeProvider(ServiceReference, Object)")
    class RemoveProvider {

        @Test
        @DisplayName("the instance is dropped from the factory's provider instances")
        void removesTheRegisteredInstance() {
            Object provider = new Object();
            Set<Object> instances = new HashSet<>();
            instances.add(provider);
            when(providerFactory.getProviderInstances()).thenReturn(instances);
            new ProviderManager<>(providerFactory).removeProvider(reference("MyProvider"), provider);
            assertFalse(instances.contains(provider));
        }

        @Test
        @DisplayName("removing an instance which was never registered is a no-op")
        void removingAnUnknownInstanceIsSilent() {
            Set<Object> instances = new HashSet<>();
            instances.add("something else");
            when(providerFactory.getProviderInstances()).thenReturn(instances);
            new ProviderManager<>(providerFactory).removeProvider(reference("MyProvider"), new Object());
            assertEquals(1, instances.size());
        }

        @Test
        @DisplayName("the removal needs the writable set the adapter exposes, an unmodifiable set fails")
        void unmodifiableProviderInstancesFail() {
            Set<Object> unmodifiable = Collections.unmodifiableSet(new HashSet<>(Collections.singletonList("p")));
            when(providerFactory.getProviderInstances()).thenReturn(unmodifiable);
            assertThrows(UnsupportedOperationException.class,
                    () -> new ProviderManager<>(providerFactory).removeProvider(reference("MyProvider"), "p"));
        }

        @Test
        @DisplayName("a null provider is removed through the set contract, no null check is done")
        void nullProviderRemoval() {
            Set<Object> instances = new HashSet<>();
            instances.add(null);
            when(providerFactory.getProviderInstances()).thenReturn(instances);
            new ProviderManager<>(providerFactory).removeProvider(reference("MyProvider"), null);
            assertTrue(instances.isEmpty());
        }

        @Test
        @DisplayName("SUSPECTED BUG: removeProvider depends on ResteasyProviderFactoryAdapter.getProviderInstances, "
                + "with the stock unmodifiable set RESTEasy throws and the provider is never released")
        void removalAgainstStockFactoryBehaviour() {
            // ResteasyProviderFactoryImpl#getProviderInstances returns Collections.unmodifiableSet(...),
            // ProviderManager#removeProvider would always throw unless the adapter overrides the method.
            when(providerFactory.getProviderInstances())
                    .thenReturn(Collections.unmodifiableSet(new HashSet<>(Collections.singletonList("p"))));
            ProviderManager<Object> manager = new ProviderManager<>(providerFactory);
            assertThrows(UnsupportedOperationException.class,
                    () -> manager.removeProvider(reference("MyProvider"), "p"));
        }
    }
}
