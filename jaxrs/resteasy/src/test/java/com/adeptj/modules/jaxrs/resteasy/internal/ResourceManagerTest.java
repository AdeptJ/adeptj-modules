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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.ServiceReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ResourceManager}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ResourceManager")
class ResourceManagerTest {

    @Mock
    private Registry registry;

    @SuppressWarnings("unchecked")
    private static ServiceReference<Object> reference(String resourceName) {
        ServiceReference<Object> reference = mock(ServiceReference.class);
        // the name is only read on the logging paths, so the stubbing must stay lenient
        lenient().when(reference.getProperty(ResteasyConstants.KEY_RESOURCE_NAME)).thenReturn(resourceName);
        return reference;
    }

    @Nested
    @DisplayName("#addResource(ServiceReference, Object)")
    class AddResource {

        @Test
        @DisplayName("the resource is registered as a singleton and handed back for tracking")
        void registersASingletonResource() {
            Object resource = new Object();
            assertSame(resource, new ResourceManager<>(registry).addResource(reference("MyResource"), resource));
            verify(registry).addSingletonResource(resource);
        }

        @Test
        @DisplayName("a null service is not registered and is not tracked")
        void nullResourceIsNotRegistered() {
            assertNull(new ResourceManager<>(registry).addResource(reference("MyResource"), null));
            verify(registry, never()).addSingletonResource(any());
        }

        @Test
        @DisplayName("the resource name property is what gets logged for a null service")
        void logsTheResourceName() {
            ServiceReference<Object> reference = reference("MyResource");
            new ResourceManager<>(registry).addResource(reference, null);
            verify(reference).getProperty(ResteasyConstants.KEY_RESOURCE_NAME);
        }

        @Test
        @DisplayName("an ambiguous URI failure propagates to the tracker")
        void registrationFailurePropagates() {
            Object resource = new Object();
            doThrow(new IllegalStateException("Ambiguous URI")).when(registry).addSingletonResource(resource);
            ResourceManager<Object> manager = new ResourceManager<>(registry);
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> manager.addResource(reference("MyResource"), resource));
            assertEquals("Ambiguous URI", thrown.getMessage());
        }

        @ParameterizedTest(name = "resource name [{0}] is still registered")
        @CsvSource(delimiter = '|', nullValues = {"<null>"}, value = {
                "MyResource",
                "<null>",
                "'   '",
                "/api/foo"
        })
        void registrationDoesNotDependOnTheNameProperty(String resourceName) {
            Object resource = new Object();
            assertSame(resource, new ResourceManager<>(registry).addResource(reference(resourceName), resource));
            verify(registry).addSingletonResource(resource);
        }

        @Test
        @DisplayName("a proxied resource is registered under its own instance, RESTEasy derives the class")
        void proxyInstanceIsPassedAsIs() {
            Object proxy = new Object();
            new ResourceManager<>(registry).addResource(reference("MyResource"), proxy);
            verify(registry).addSingletonResource(proxy);
        }
    }

    @Nested
    @DisplayName("#removeResource(ServiceReference, Object)")
    class RemoveResource {

        @Test
        @DisplayName("registrations of the runtime class are removed")
        void removesByRuntimeClass() {
            SubResource resource = new SubResource();
            new ResourceManager<>(registry).removeResource(reference("MyResource"), resource);
            verify(registry).removeRegistrations(SubResource.class);
        }

        @Test
        @DisplayName("the declared type of the caller is irrelevant, the runtime class wins")
        void declaredTypeIsIrrelevant() {
            Object resource = new SubResource();
            new ResourceManager<Object>(registry).removeResource(reference("MyResource"), resource);
            verify(registry).removeRegistrations(SubResource.class);
        }

        @Test
        @DisplayName("a null resource fails with NullPointerException, the NotNull hint is not enforced")
        void nullResourceThrows() {
            assertThrows(NullPointerException.class,
                    () -> new ResourceManager<>(registry).removeResource(reference("MyResource"), null));
            verify(registry, never()).removeRegistrations(any(Class.class));
        }

        @Test
        @DisplayName("a failing removal propagates to the tracker")
        void removalFailurePropagates() {
            doThrow(new IllegalStateException("locked registry")).when(registry)
                    .removeRegistrations(SubResource.class);
            ResourceManager<Object> manager = new ResourceManager<>(registry);
            assertThrows(IllegalStateException.class,
                    () -> manager.removeResource(reference("MyResource"), new SubResource()));
        }
    }

    private static class SubResource {
    }
}
