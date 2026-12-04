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

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import org.jboss.resteasy.core.providerfactory.ResteasyProviderFactoryImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ResteasyProviderFactoryAdapter}.
 */
@DisplayName("ResteasyProviderFactoryAdapter")
class ResteasyProviderFactoryAdapterTest {

    /**
     * A stand in for a JAX-RS provider that implements a real JAX-RS contract.
     */
    public static class RecordFilter implements ContainerRequestFilter {
        @Override
        public void filter(ContainerRequestContext requestContext) throws IOException {
            // no-op
        }
    }

    @Nested
    @DisplayName("#registerProvider(Class, Integer, boolean, Map)")
    class RegisterProvider {

        @Test
        @DisplayName("a provider named in the skip list is not deployed")
        void skipListedProviderIsNotDeployed() {
            ResteasyProviderFactoryAdapter adapter =
                    new ResteasyProviderFactoryAdapter(new String[]{RecordFilter.class.getName()});
            adapter.registerProvider(RecordFilter.class, null, false, null);
            assertFalse(adapter.getProviderClasses().contains(RecordFilter.class));
        }

        @Test
        @DisplayName("a provider which is not skip listed is deployed as usual")
        void nonSkipListedProviderIsDeployed() {
            ResteasyProviderFactoryAdapter adapter =
                    new ResteasyProviderFactoryAdapter(new String[]{"com.acme.UnrelatedProvider"});
            adapter.registerProvider(RecordFilter.class, null, false, null);
            assertTrue(adapter.getProviderClasses().contains(RecordFilter.class));
        }

        @Test
        @DisplayName("only the skip listed entry disappears, the others are untouched")
        void onlyTheListedProviderIsSkipped() {
            ResteasyProviderFactoryAdapter adapter =
                    new ResteasyProviderFactoryAdapter(new String[]{"java.lang.String"});
            adapter.registerProvider(String.class, null, false, null);
            adapter.registerProvider(Long.class, null, false, null);
            assertFalse(adapter.getProviderClasses().contains(String.class));
            assertTrue(adapter.getProviderClasses().contains(Long.class));
        }

        @Test
        @DisplayName("an empty skip list skips nothing")
        void emptySkipListSkipsNothing() {
            ResteasyProviderFactoryAdapter adapter = new ResteasyProviderFactoryAdapter(new String[0]);
            adapter.registerProvider(RecordFilter.class, null, false, null);
            assertTrue(adapter.getProviderClasses().contains(RecordFilter.class));
        }

        @Test
        @DisplayName("a null skip list skips nothing instead of failing")
        void nullSkipListSkipsNothing() {
            ResteasyProviderFactoryAdapter adapter = new ResteasyProviderFactoryAdapter(null);
            adapter.registerProvider(RecordFilter.class, null, false, null);
            assertTrue(adapter.getProviderClasses().contains(RecordFilter.class));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a skip list entry with stray whitespace silently never matches")
        void whitespaceInSkipListEntryNeverMatches() {
            // ResteasyProviderFactoryAdapter#registerProvider uses ArrayUtils.contains, the entries
            // are compared verbatim, there is no trim().
            ResteasyProviderFactoryAdapter adapter =
                    new ResteasyProviderFactoryAdapter(new String[]{"  java.lang.String", "java.lang.Long "});
            adapter.registerProvider(String.class, null, false, null);
            adapter.registerProvider(Long.class, null, false, null);
            assertTrue(adapter.getProviderClasses().contains(String.class));
            assertTrue(adapter.getProviderClasses().contains(Long.class));
        }

        @Test
        @DisplayName("every entry of the skip list is honoured")
        void everyEntryIsHonoured() {
            ResteasyProviderFactoryAdapter adapter = new ResteasyProviderFactoryAdapter(
                    new String[]{String.class.getName(), Long.class.getName(), RecordFilter.class.getName()});
            adapter.registerProvider(String.class, null, false, null);
            adapter.registerProvider(Long.class, null, false, null);
            adapter.registerProvider(RecordFilter.class, null, false, null);
            assertTrue(adapter.getProviderClasses().isEmpty(), adapter.getProviderClasses().toString());
        }

        @Test
        @DisplayName("a sub type is not skipped by its super class name")
        void subTypesAreNotSkipped() {
            ResteasyProviderFactoryAdapter adapter =
                    new ResteasyProviderFactoryAdapter(new String[]{"java.lang.CharSequence"});
            adapter.registerProvider(String.class, null, false, null);
            assertTrue(adapter.getProviderClasses().contains(String.class));
        }

        @Test
        @DisplayName("a skip list entry matches only the exact class name of the provider")
        void matchingIsOnTheExactClassName() {
            ResteasyProviderFactoryAdapter adapter =
                    new ResteasyProviderFactoryAdapter(new String[]{"java.lang.StringBuilder"});
            adapter.registerProvider(String.class, null, false, null);
            assertTrue(adapter.getProviderClasses().contains(String.class), "an unrelated entry must not match");
            adapter.registerProvider(StringBuilder.class, null, false, null);
            assertFalse(adapter.getProviderClasses().contains(StringBuilder.class), "the listed class is skipped");
        }

        @Test
        @DisplayName("the configured default skip list really skips RESTEasy's own validator resolver")
        void defaultSkipListSkipsTheResteasyValidatorContextResolver() throws Exception {
            Class<?> resteasyResolver =
                    Class.forName("org.jboss.resteasy.plugins.validation.ValidatorContextResolver");
            ResteasyProviderFactoryAdapter adapter = new ResteasyProviderFactoryAdapter(new String[]{
                    "org.jboss.resteasy.plugins.validation.ValidatorContextResolver",
                    "org.jboss.resteasy.plugins.validation.ValidatorContextResolverCDI"});
            adapter.registerProvider(resteasyResolver, null, false, null);
            assertFalse(adapter.getProviderClasses().contains(resteasyResolver));
            adapter.registerProvider(RecordFilter.class, null, false, null);
            assertTrue(adapter.getProviderClasses().contains(RecordFilter.class));
        }
    }

    @Nested
    @DisplayName("#getProviderInstances()")
    class ProviderInstances {

        @Test
        @DisplayName("the writable set is exposed so that providers can be unregistered again")
        void exposesTheWritableSet() {
            ResteasyProviderFactoryAdapter adapter = new ResteasyProviderFactoryAdapter(new String[0]);
            Object provider = new Object();
            adapter.registerProviderInstance(provider);
            assertTrue(adapter.getProviderInstances().contains(provider));
            assertTrue(adapter.getProviderInstances().remove(provider));
            assertFalse(adapter.getProviderInstances().contains(provider));
        }

        @Test
        @DisplayName("the exposed set is the live one, not a copy")
        void setIsLive() {
            ResteasyProviderFactoryAdapter adapter = new ResteasyProviderFactoryAdapter(new String[0]);
            Object provider = new Object();
            adapter.registerProviderInstance(provider);
            assertEquals(1, adapter.getProviderInstances().size());
            adapter.getProviderInstances().clear();
            assertEquals(0, adapter.getProviderInstances().size());
        }

        @Test
        @DisplayName("SUSPECTED BUG: the stock factory only hands out an unmodifiable set, which is why "
                + "ProviderManager#removeProvider cannot work against ResteasyProviderFactoryImpl")
        void stockFactorySetIsUnmodifiable() {
            ResteasyProviderFactoryImpl stock = new ResteasyProviderFactoryImpl();
            Object provider = new Object();
            stock.registerProviderInstance(provider);
            try {
                stock.getProviderInstances().remove(provider);
                throw new AssertionError("expected UnsupportedOperationException from the stock factory");
            } catch (UnsupportedOperationException expected) {
                assertTrue(stock.getProviderInstances().contains(provider));
            }
        }

        @Test
        @DisplayName("registering an instance is unaffected by the class based skip list")
        void instancesAreNeverSkipped() {
            ResteasyProviderFactoryAdapter adapter = new ResteasyProviderFactoryAdapter(
                    new String[]{String.class.getName()});
            adapter.registerProviderInstance("skip me not");
            assertNotNull(adapter.getProviderInstances().stream().filter("skip me not"::equals).findFirst().orElse(null));
        }

        @Test
        @DisplayName("the adapter is a drop in replacement for the stock factory")
        void isAResteasyProviderFactory() {
            assertEquals(ResteasyProviderFactoryImpl.class, ResteasyProviderFactoryAdapter.class.getSuperclass());
            assertTrue(org.jboss.resteasy.spi.ResteasyProviderFactory.class
                    .isAssignableFrom(ResteasyProviderFactoryAdapter.class));
        }
    }
}
