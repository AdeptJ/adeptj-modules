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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.jboss.resteasy.spi.ResteasyDeployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ResteasyConstants}.
 */
@DisplayName("ResteasyConstants")
class ResteasyConstantsTest {

    @Test
    @DisplayName("the proxy servlet is registered under a meaningful name")
    void proxyServletName() {
        assertEquals("AdeptJ RESTEasy ProxyServlet", ResteasyConstants.RESTEASY_PROXY_SERVLET_NAME);
    }

    @Test
    @DisplayName("the dispatcher is mapped to the root path")
    void dispatcherServletPath() {
        assertEquals("/", ResteasyConstants.RESTEASY_DISPATCHER_SERVLET_PATH);
    }

    @Test
    @DisplayName("the JAX-RS whiteboard name properties used to classify services")
    void whiteboardKeys() {
        assertEquals("osgi.jaxrs.provider.name", ResteasyConstants.KEY_PROVIDER_NAME);
        assertEquals("osgi.jaxrs.resource.name", ResteasyConstants.KEY_RESOURCE_NAME);
    }

    @Test
    @DisplayName("the composite filter matches services carrying either whiteboard name")
    void compositeTrackerFilter() {
        assertEquals("(|(osgi.jaxrs.provider.name=*)(osgi.jaxrs.resource.name=*))",
                ResteasyConstants.COMPOSITE_TRACKER_FILTER);
        assertTrue(ResteasyConstants.COMPOSITE_TRACKER_FILTER.startsWith("(|("));
        assertTrue(ResteasyConstants.COMPOSITE_TRACKER_FILTER.contains(ResteasyConstants.KEY_PROVIDER_NAME + "=*"));
        assertTrue(ResteasyConstants.COMPOSITE_TRACKER_FILTER.contains(ResteasyConstants.KEY_RESOURCE_NAME + "=*"));
    }

    @Test
    @DisplayName("the deployment attribute key is RESTEasy's own class name")
    void deploymentAttributeKey() {
        assertEquals(ResteasyDeployment.class.getName(), ResteasyConstants.RESTEASY_DEPLOYMENT);
        assertEquals("org.jboss.resteasy.spi.ResteasyDeployment", ResteasyConstants.RESTEASY_DEPLOYMENT);
    }

    @Test
    void trueValue() {
        assertEquals("true", ResteasyConstants.VALUE_TRUE);
        assertFalse("TRUE".equals(ResteasyConstants.VALUE_TRUE));
    }

    @Test
    @DisplayName("the utility class is final with a private constructor and no state")
    void isFinalWithPrivateConstructor() throws Exception {
        assertTrue(java.lang.reflect.Modifier.isFinal(ResteasyConstants.class.getModifiers()));
        java.lang.reflect.Constructor<?>[] constructors = ResteasyConstants.class.getDeclaredConstructors();
        assertEquals(1, constructors.length);
        assertFalse(constructors[0].isAccessible());
        constructors[0].setAccessible(true);
        assertNotNull(constructors[0].newInstance());
    }
}
