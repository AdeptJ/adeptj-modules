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

import org.jboss.resteasy.spi.ResteasyDeployment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.osgi.framework.ServiceReference;
import org.osgi.service.servlet.whiteboard.HttpWhiteboardConstants;

import jakarta.servlet.ServletContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ResteasyUtil}.
 */
@DisplayName("ResteasyUtil")
class ResteasyUtilTest {

    private static final String DEPLOYMENT_KEY = "org.jboss.resteasy.spi.ResteasyDeployment";

    @Nested
    @DisplayName("#addResteasyDeployment / #removeResteasyDeployment")
    class DeploymentAttribute {

        @Test
        void storesTheDeploymentUnderTheResteasyDeploymentKey() {
            ServletContext servletContext = mock(ServletContext.class);
            ResteasyDeployment deployment = mock(ResteasyDeployment.class);
            ResteasyUtil.addResteasyDeployment(servletContext, deployment);
            verify(servletContext).setAttribute(DEPLOYMENT_KEY, deployment);
        }

        @Test
        @DisplayName("the key RESTEasy itself looks for is the class name of ResteasyDeployment")
        void keyIsTheDeploymentClassName() {
            assertEquals(ResteasyConstants.RESTEASY_DEPLOYMENT, DEPLOYMENT_KEY);
            assertEquals(org.jboss.resteasy.spi.ResteasyDeployment.class.getName(), DEPLOYMENT_KEY);
        }

        @Test
        @DisplayName("a null deployment value is still published, the annotation is not enforced")
        void nullDeploymentIsPublished() {
            ServletContext servletContext = mock(ServletContext.class);
            ResteasyUtil.addResteasyDeployment(servletContext, null);
            verify(servletContext).setAttribute(DEPLOYMENT_KEY, null);
        }

        @Test
        @DisplayName("a null ServletContext fails with NullPointerException")
        void nullServletContextThrows() {
            assertThrows(NullPointerException.class,
                    () -> ResteasyUtil.addResteasyDeployment(null, null));
        }

        @Test
        void removesTheAttribute() {
            ServletContext servletContext = mock(ServletContext.class);
            ResteasyUtil.removeResteasyDeployment(servletContext);
            verify(servletContext).removeAttribute(DEPLOYMENT_KEY);
        }

        @Test
        void removeToleratesAMissingAttribute() {
            ServletContext servletContext = mock(ServletContext.class);
            ResteasyUtil.removeResteasyDeployment(servletContext);
            ResteasyUtil.removeResteasyDeployment(servletContext);
            verify(servletContext, times(2)).removeAttribute(DEPLOYMENT_KEY);
        }

        @Test
        void nullServletContextRemovalThrows() {
            assertThrows(NullPointerException.class, () -> ResteasyUtil.removeResteasyDeployment(null));
        }
    }

    @Nested
    @DisplayName("#getResourceName / #getProviderName")
    class Names {

        @Test
        @SuppressWarnings("unchecked")
        void readsTheResourceNameProperty() {
            ServiceReference<Object> reference = mock(ServiceReference.class);
            when(reference.getProperty(ResteasyConstants.KEY_RESOURCE_NAME)).thenReturn("MyResource");
            assertEquals("MyResource", ResteasyUtil.getResourceName(reference));
            verify(reference).getProperty("osgi.jaxrs.resource.name");
        }

        @Test
        @SuppressWarnings("unchecked")
        void readsTheProviderNameProperty() {
            ServiceReference<Object> reference = mock(ServiceReference.class);
            when(reference.getProperty(ResteasyConstants.KEY_PROVIDER_NAME)).thenReturn("MyProvider");
            assertEquals("MyProvider", ResteasyUtil.getProviderName(reference));
            verify(reference).getProperty("osgi.jaxrs.provider.name");
        }

        @Test
        @SuppressWarnings("unchecked")
        void missingPropertyYieldsNull() {
            ServiceReference<Object> reference = mock(ServiceReference.class);
            assertNull(ResteasyUtil.getResourceName(reference));
            assertNull(ResteasyUtil.getProviderName(reference));
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("SUSPECTED BUG: a non String property value throws ClassCastException")
        void nonStringPropertyValueThrows() {
            ServiceReference<Object> reference = mock(ServiceReference.class);
            when(reference.getProperty(ResteasyConstants.KEY_RESOURCE_NAME)).thenReturn(42);
            assertThrows(ClassCastException.class, () -> ResteasyUtil.getResourceName(reference));
        }

        @Test
        @SuppressWarnings("unchecked")
        void theTwoKeysAreIndependent() {
            ServiceReference<Object> reference = mock(ServiceReference.class);
            when(reference.getProperty(ResteasyConstants.KEY_PROVIDER_NAME)).thenReturn("P");
            assertEquals("P", ResteasyUtil.getProviderName(reference));
            assertNull(ResteasyUtil.getResourceName(reference));
        }

        @Test
        @DisplayName("a null reference fails with NullPointerException")
        void nullReferenceThrows() {
            assertThrows(NullPointerException.class, () -> ResteasyUtil.getResourceName(null));
            assertThrows(NullPointerException.class, () -> ResteasyUtil.getProviderName(null));
        }
    }

    @Nested
    @DisplayName("#isProvider / #isResource")
    class Classification {

        @SuppressWarnings("unchecked")
        private ServiceReference<Object> reference(String providerName, String resourceName) {
            ServiceReference<Object> reference = mock(ServiceReference.class);
            when(reference.getProperty(ResteasyConstants.KEY_PROVIDER_NAME)).thenReturn(providerName);
            when(reference.getProperty(ResteasyConstants.KEY_RESOURCE_NAME)).thenReturn(resourceName);
            return reference;
        }

        @ParameterizedTest(name = "provider=[{0}] resource=[{1}] -> isProvider={2}, isResource={3}")
        @CsvSource(delimiter = '|', nullValues = {"<null>"}, value = {
                "MyProvider | <null>     | true  | false",
                "<null>     | MyResource | false | true",
                "MyProvider | MyResource | true  | true",
                "           |            | false | false",
                "SPACE      | <null>     | true  | false",
                "           | SPACE      | false | true"
        })
        void classifiesByTheWhiteboardNameProperties(String providerName, String resourceName,
                                                     boolean provider, boolean resource) {
            String providerValue = "SPACE".equals(providerName) ? " " : providerName;
            String resourceValue = "SPACE".equals(resourceName) ? " " : resourceName;
            ServiceReference<Object> reference = reference(providerValue, resourceValue);
            assertEquals(provider, ResteasyUtil.isProvider(reference));
            assertEquals(resource, ResteasyUtil.isResource(reference));
        }

        @Test
        @DisplayName("a whitespace only name counts as a provider, isNotEmpty is used, not isNotBlank")
        void whitespaceNamesAreTreatedAsPresent() {
            assertTrue(ResteasyUtil.isProvider(reference(" ", null)));
            assertTrue(ResteasyUtil.isResource(reference(null, " ")));
        }

        @Test
        void anUnannotatedServiceIsNeither() {
            ServiceReference<Object> reference = reference(null, null);
            assertFalse(ResteasyUtil.isProvider(reference));
            assertFalse(ResteasyUtil.isResource(reference));
            verify(reference).getProperty(ResteasyConstants.KEY_PROVIDER_NAME);
            verify(reference).getProperty(ResteasyConstants.KEY_RESOURCE_NAME);
        }
    }

    @Nested
    @DisplayName("whiteboard key constants")
    class Keys {

        @Test
        void resourceAndProviderKeys() {
            assertEquals("osgi.jaxrs.provider.name", ResteasyConstants.KEY_PROVIDER_NAME);
            assertEquals("osgi.jaxrs.resource.name", ResteasyConstants.KEY_RESOURCE_NAME);
        }

        @Test
        @DisplayName("the servlet init parameter prefix of the component property type")
        void servletInitParameterPrefix() {
            assertEquals(HttpWhiteboardConstants.HTTP_WHITEBOARD_SERVLET_INIT_PARAM_PREFIX + "resteasy.",
                    ResteasyServletInitParameters.PREFIX_);
            // the Servlet Whiteboard prefix is "servlet.init.", so the generated component property
            // for servlet_mapping_prefix is servlet.init.resteasy.servlet_mapping_prefix
            assertEquals("servlet.init.resteasy.", ResteasyServletInitParameters.PREFIX_);
        }

        @Test
        void trueValueConstant() {
            assertEquals("true", ResteasyConstants.VALUE_TRUE);
        }
    }
}
