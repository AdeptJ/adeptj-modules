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

package com.adeptj.modules.commons.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Filter;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.util.tracker.ServiceTracker;

import java.util.Dictionary;
import java.util.Hashtable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link OSGiUtil}.
 *
 * <p>The OSGi runtime is entirely mocked: no framework is started. Filter tests assert the exact
 * LDAP expression handed to {@link BundleContext#createFilter(String)}, which is the logic under
 * test, instead of trying to evaluate a real filter.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OSGiUtil")
class OSGiUtilTest {

    @Mock
    private BundleContext bundleContext;

    @Nested
    @DisplayName("#isFragment(Bundle) / #isNotFragment(Bundle)")
    class FragmentDetection {

        @Test
        @DisplayName("a bundle exposing a Fragment-Host header is a fragment")
        void detectsFragment() {
            Bundle bundle = mock(Bundle.class);
            when(bundle.getHeaders()).thenReturn(headers("Fragment-Host", "com.adeptj.host"));
            assertTrue(OSGiUtil.isFragment(bundle));
            assertFalse(OSGiUtil.isNotFragment(bundle));
        }

        @Test
        @DisplayName("a bundle without a Fragment-Host header is not a fragment")
        void detectsNonFragment() {
            Bundle bundle = mock(Bundle.class);
            when(bundle.getHeaders()).thenReturn(headers("Bundle-SymbolicName", "com.adeptj.bundle"));
            assertFalse(OSGiUtil.isFragment(bundle));
            assertTrue(OSGiUtil.isNotFragment(bundle));
        }

        @Test
        @DisplayName("an empty header set means it is not a fragment")
        void emptyHeadersMeanNotFragment() {
            Bundle bundle = mock(Bundle.class);
            when(bundle.getHeaders()).thenReturn(headers());
            assertFalse(OSGiUtil.isFragment(bundle));
        }

        @Test
        @DisplayName("a present but empty Fragment-Host value still counts as a fragment")
        void emptyValueStillCountsAsFragment() {
            Bundle bundle = mock(Bundle.class);
            when(bundle.getHeaders()).thenReturn(headers("Fragment-Host", ""));
            assertTrue(OSGiUtil.isFragment(bundle));
        }

        @Test
        void headerLookupUsesTheFragmentHostConstant() {
            assertEquals("Fragment-Host", org.osgi.framework.Constants.FRAGMENT_HOST);
        }
    }

    @Nested
    @DisplayName("#specificServiceAndFilter")
    class SpecificServiceAndFilter {

        @Test
        void buildsAnAndFilterForTheObjectClass() throws InvalidSyntaxException {
            Filter filter = mock(Filter.class);
            when(bundleContext.createFilter("(&(objectClass=java.lang.String)(target=my-target))"))
                    .thenReturn(filter);

            Filter result = OSGiUtil.specificServiceAndFilter(bundleContext, String.class, "(target=my-target)");

            assertSame(filter, result);
            verify(bundleContext).createFilter("(&(objectClass=java.lang.String)(target=my-target))");
        }

        @Test
        @DisplayName("the caller supplies a complete parenthesized expression, which is appended verbatim")
        void appendsTheCallerExpressionVerbatim() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString())).thenReturn(mock(Filter.class));

            OSGiUtil.specificServiceAndFilter(bundleContext, String.class, "target=my-target");

            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(bundleContext).createFilter(captor.capture());
            // no parentheses are added around the caller supplied expression
            assertEquals("(&(objectClass=java.lang.String)target=my-target)", captor.getValue());
        }

        @Test
        void composesFilterForAnyObjectClass() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString())).thenReturn(mock(Filter.class));
            OSGiUtil.specificServiceAndFilter(bundleContext, Runnable.class, "(foo=bar)");

            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(bundleContext).createFilter(captor.capture());
            assertEquals("(&(objectClass=java.lang.Runnable)(foo=bar))", captor.getValue());
        }

        @Test
        @DisplayName("a malformed filter is translated into IllegalArgumentException")
        void translatesInvalidSyntax() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString()))
                    .thenThrow(new InvalidSyntaxException("bad filter", "unbalanced parenthesis"));

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> OSGiUtil.specificServiceAndFilter(bundleContext, String.class, ")"));
            assertInstanceOf(InvalidSyntaxException.class, thrown.getCause());
        }
    }

    @Nested
    @DisplayName("#specificServiceOrFilter")
    class SpecificServiceOrFilter {

        @Test
        void buildsAnOrFilterForTheObjectClass() throws InvalidSyntaxException {
            Filter filter = mock(Filter.class);
            when(bundleContext.createFilter("(|(objectClass=java.lang.String)(a=1))")).thenReturn(filter);

            assertSame(filter, OSGiUtil.specificServiceOrFilter(bundleContext, String.class, "(a=1)"));
        }

        @Test
        void usesTheOrConnectorNotTheAndConnector() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString())).thenReturn(mock(Filter.class));
            OSGiUtil.specificServiceOrFilter(bundleContext, String.class, "(a=1)");

            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(bundleContext).createFilter(captor.capture());
            assertTrue(captor.getValue().startsWith("(|("), captor.getValue());
        }

        @Test
        void translatesInvalidSyntax() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString()))
                    .thenThrow(new InvalidSyntaxException("bad or filter", "unbalanced parenthesis"));
            assertThrows(IllegalArgumentException.class,
                    () -> OSGiUtil.specificServiceOrFilter(bundleContext, String.class, ")"));
        }
    }

    @Nested
    @DisplayName("#anyServiceFilter")
    class AnyServiceFilter {

        @Test
        void matchesEveryObjectClass() throws InvalidSyntaxException {
            Filter filter = mock(Filter.class);
            when(bundleContext.createFilter("(&(objectClass=*)(target=x))")).thenReturn(filter);

            assertSame(filter, OSGiUtil.anyServiceFilter(bundleContext, "(target=x)"));
        }

        @Test
        void usesTheWildcardObjectClass() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString())).thenReturn(mock(Filter.class));
            OSGiUtil.anyServiceFilter(bundleContext, "(foo=bar)");

            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(bundleContext).createFilter(captor.capture());
            assertEquals("(&(objectClass=*)(foo=bar))", captor.getValue());
        }

        @Test
        void translatesInvalidSyntax() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString()))
                    .thenThrow(new InvalidSyntaxException("bad any-service filter", "unbalanced parenthesis"));
            assertThrows(IllegalArgumentException.class,
                    () -> OSGiUtil.anyServiceFilter(bundleContext, "("));
        }
    }

    @Nested
    @DisplayName("filter syntax shapes")
    class FilterShapes {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', value = {
                "java.lang.String|(&(objectClass=java.lang.String)(a=1))",
                "java.lang.Long|(&(objectClass=java.lang.Long)(a=1))",
                "java.util.Map|(&(objectClass=java.util.Map)(a=1))"
        })
        void objectClassNameIsInterpolated(String className, String expectedFilter) throws Exception {
            when(bundleContext.createFilter(anyString())).thenReturn(mock(Filter.class));
            Class<?> objectClass = Class.forName(className);

            OSGiUtil.specificServiceAndFilter(bundleContext, objectClass, "(a=1)");

            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(bundleContext).createFilter(captor.capture());
            assertEquals(expectedFilter, captor.getValue());
        }

        @Test
        @DisplayName("the composite JAX-RS filter used by CompositeServiceTracker is well formed")
        void wrapsARealProductionCompositeFilter() throws InvalidSyntaxException {
            when(bundleContext.createFilter(anyString())).thenReturn(mock(Filter.class));
            String jaxrsFilter = "(|(osgi.jaxrs.provider.name=*)(osgi.jaxrs.resource.name=*))";

            OSGiUtil.anyServiceFilter(bundleContext, jaxrsFilter);

            ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
            verify(bundleContext).createFilter(captor.capture());
            assertEquals("(&(objectClass=*)" + jaxrsFilter + ")", captor.getValue());
        }
    }

    @Nested
    @DisplayName("#close(ServiceTracker)")
    class Close {

        @Test
        @SuppressWarnings("unchecked")
        void closesTheTracker() {
            ServiceTracker<String, Object> tracker = mock(ServiceTracker.class);
            OSGiUtil.close(tracker);
            verify(tracker).close();
            verifyNoMoreInteractions(tracker);
        }

        @Test
        void toleratesANullTracker() {
            OSGiUtil.close(null);
            // nothing to verify: the call must simply not blow up
        }

        @Test
        @SuppressWarnings("unchecked")
        void propagatesExceptionsFromClose() {
            ServiceTracker<String, Object> tracker = mock(ServiceTracker.class);
            doThrow(new IllegalStateException("already closed")).when(tracker).close();
            assertThrows(IllegalStateException.class, () -> OSGiUtil.close(tracker));
        }
    }

    @Nested
    @DisplayName("#closeQuietly(ServiceTracker)")
    class CloseQuietly {

        @Test
        @SuppressWarnings("unchecked")
        void closesTheTracker() {
            ServiceTracker<String, Object> tracker = mock(ServiceTracker.class);
            OSGiUtil.closeQuietly(tracker);
            verify(tracker).close();
        }

        @Test
        void toleratesANullTracker() {
            OSGiUtil.closeQuietly(null);
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("swallows exceptions thrown by close()")
        void swallowsExceptions() {
            ServiceTracker<String, Object> tracker = mock(ServiceTracker.class);
            doThrow(new RuntimeException("boom")).when(tracker).close();
            OSGiUtil.closeQuietly(tracker);
            verify(tracker).close();
        }
    }

    @Nested
    @DisplayName("#unregisterService(ServiceRegistration)")
    class UnregisterService {

        @Test
        @SuppressWarnings("unchecked")
        void unregistersTheGivenRegistration() {
            ServiceRegistration<String> registration = mock(ServiceRegistration.class);
            OSGiUtil.unregisterService(registration);
            verify(registration).unregister();
        }

        @Test
        @DisplayName("a null registration is ignored instead of throwing NPE")
        void toleratesNullRegistration() {
            OSGiUtil.unregisterService(null);
        }

        @Test
        @SuppressWarnings("unchecked")
        void unregistersOnEveryCall() {
            ServiceRegistration<String> registration = mock(ServiceRegistration.class);
            OSGiUtil.unregisterService(registration);
            OSGiUtil.unregisterService(registration);
            verify(registration, org.mockito.Mockito.times(2)).unregister();
        }
    }

    @Nested
    @DisplayName("#getServiceDesc(ServiceReference)")
    class GetServiceDesc {

        @Test
        @SuppressWarnings("unchecked")
        void returnsTheServiceDescriptionProperty() {
            ServiceReference<String> reference = mock(ServiceReference.class);
            when(reference.getProperty(org.osgi.framework.Constants.SERVICE_DESCRIPTION))
                    .thenReturn("AdeptJ Test Service");
            assertEquals("AdeptJ Test Service", OSGiUtil.getServiceDesc(reference));
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("a missing description is stringified as 'null' rather than throwing")
        void missingPropertyBecomesNullString() {
            ServiceReference<String> reference = mock(ServiceReference.class);
            when(reference.getProperty(org.osgi.framework.Constants.SERVICE_DESCRIPTION)).thenReturn(null);
            assertEquals("null", OSGiUtil.getServiceDesc(reference));
        }

        @Test
        @SuppressWarnings("unchecked")
        void nonStringPropertiesAreStringified() {
            ServiceReference<String> reference = mock(ServiceReference.class);
            when(reference.getProperty(org.osgi.framework.Constants.SERVICE_DESCRIPTION)).thenReturn(42);
            assertEquals("42", OSGiUtil.getServiceDesc(reference));
        }
    }

    @Test
    @DisplayName("mocked collaborators stay untouched until the utility acts on them")
    @SuppressWarnings("unchecked")
    void mocksHaveNoInteractionsBeforeTheCall() {
        ServiceTracker<String, Object> tracker = mock(ServiceTracker.class);
        ServiceRegistration<String> registration = mock(ServiceRegistration.class);
        verifyNoInteractions(tracker, registration);
        OSGiUtil.close(tracker);
        verify(tracker).close();
        verifyNoInteractions(registration);
    }

    /**
     * Bundle#getHeaders returns a {@link Dictionary} in the OSGi R8 API.
     */
    private static Dictionary<String, String> headers(String... keysAndValues) {
        Dictionary<String, String> dictionary = new Hashtable<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            dictionary.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return dictionary;
    }
}
