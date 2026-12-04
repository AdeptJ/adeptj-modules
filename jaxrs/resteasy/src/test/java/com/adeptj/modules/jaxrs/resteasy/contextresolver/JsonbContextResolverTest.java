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

package com.adeptj.modules.jaxrs.resteasy.contextresolver;

import com.adeptj.modules.commons.utils.JakartaJsonUtil;
import jakarta.annotation.Priority;
import jakarta.json.bind.Jsonb;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.ext.Provider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JsonbContextResolver}.
 */
@DisplayName("JsonbContextResolver")
class JsonbContextResolverTest {

    private final JsonbContextResolver resolver = new JsonbContextResolver();

    @Nested
    @DisplayName("#getContext(Class)")
    class GetContext {

        @ParameterizedTest(name = "type {0} gets the shared Jsonb")
        @ValueSource(classes = {String.class, Object.class, Integer.class, int.class, Object[].class})
        void alwaysReturnsTheSharedJsonb(Class<?> type) {
            assertSame(JakartaJsonUtil.getJsonb(), resolver.getContext(type));
        }

        @Test
        @DisplayName("RESTEasy passes null while bootstrapping: null type still resolves Jsonb")
        void nullTypeStillReturnsJsonb() {
            Jsonb jsonb = resolver.getContext(null);
            assertNotNull(jsonb);
            assertSame(JakartaJsonUtil.getJsonb(), jsonb);
        }

        @Test
        @DisplayName("every call is the very same cached Jsonb instance, no instance is created per type")
        void isCacheBacked() {
            assertSame(resolver.getContext(String.class), resolver.getContext(Long.class));
        }

        @Test
        @DisplayName("the resolved Jsonb is usable, proving the JSON-P/JSON-B providers are wired")
        void resolvedJsonbSerializes() {
            assertEqualsJson("{\"a\":1}", resolver.getContext(Object.class).toJson(new SimpleBean(1)));
        }

        private void assertEqualsJson(String expected, String actual) {
            assertTrue(actual.replace(" ", "").equals(expected.replace(" ", "")),
                    "expected " + expected + " but was " + actual);
        }
    }

    @Nested
    @DisplayName("provider annotations")
    class Annotations {

        @Test
        void priorityIsFiveThousand() {
            Priority priority = JsonbContextResolver.class.getAnnotation(Priority.class);
            assertNotNull(priority);
            assertEquals(5000, priority.value());
            assertEquals(5000, JsonbContextResolver.PRIORITY);
        }

        @Test
        @DisplayName("a JAX-RS resource type is also accepted, the resolver is type agnostic")
        void resolverIsAnnotatedAsProvider() {
            assertNotNull(JsonbContextResolver.class.getAnnotation(Provider.class));
        }

        @Test
        void declaresJsonMediaTypes() {
            Produces produces = JsonbContextResolver.class.getAnnotation(Produces.class);
            assertNotNull(produces);
            assertArrayEquals(new String[]{"application/json", "application/*+json", "text/json"},
                    produces.value());
        }
    }

    public static class SimpleBean {

        private final int a;

        public SimpleBean(int a) {
            this.a = a;
        }

        public int getA() {
            return a;
        }
    }
}
