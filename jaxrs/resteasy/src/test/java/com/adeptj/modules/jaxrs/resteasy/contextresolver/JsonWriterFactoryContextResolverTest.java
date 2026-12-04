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
import jakarta.json.JsonWriterFactory;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link JsonWriterFactoryContextResolver}.
 */
@DisplayName("JsonWriterFactoryContextResolver")
class JsonWriterFactoryContextResolverTest {

    private final JsonWriterFactoryContextResolver resolver = new JsonWriterFactoryContextResolver();

    @Nested
    @DisplayName("#getContext(Class)")
    class GetContext {

        @Test
        void returnsTheSharedFactoryForTheWriterFactoryType() {
            assertSame(JakartaJsonUtil.getJsonWriterFactory(), resolver.getContext(JsonWriterFactory.class));
        }

        @ParameterizedTest(name = "type {0} resolves to null")
        @ValueSource(classes = {String.class, Object.class, Long.class, long.class})
        void returnsNullForAnyOtherType(Class<?> type) {
            assertNull(resolver.getContext(type));
        }

        @Test
        @DisplayName("the reader factory type is not served by this resolver")
        void readerFactoryTypeResolvesToNull() {
            assertNull(resolver.getContext(jakarta.json.JsonReaderFactory.class));
        }

        @Test
        void nullTypeResolvesToNull() {
            assertNull(resolver.getContext(null));
        }

        @Test
        @DisplayName("exact type equality is used, an implementation class is not matched")
        void implementationClassIsNotMatched() {
            JsonWriterFactory implementation = mock(JsonWriterFactory.class);
            assertNull(resolver.getContext(implementation.getClass()));
        }

        @Test
        void isCacheBacked() {
            assertSame(resolver.getContext(JsonWriterFactory.class), resolver.getContext(JsonWriterFactory.class));
        }
    }

    @Nested
    @DisplayName("provider annotations")
    class Annotations {

        @Test
        void priorityIsSixThousand() {
            Priority priority = JsonWriterFactoryContextResolver.class.getAnnotation(Priority.class);
            assertNotNull(priority);
            assertEquals(6000, JsonWriterFactoryContextResolver.PRIORITY);
            assertEquals(6000, priority.value());
        }

        @Test
        void isAProvider() {
            assertNotNull(JsonWriterFactoryContextResolver.class.getAnnotation(Provider.class));
        }

        @Test
        void declaresJsonMediaTypes() {
            Produces produces = JsonWriterFactoryContextResolver.class.getAnnotation(Produces.class);
            assertNotNull(produces);
            assertArrayEquals(new String[]{"application/json", "application/*+json", "text/json"},
                    produces.value());
        }
    }
}
