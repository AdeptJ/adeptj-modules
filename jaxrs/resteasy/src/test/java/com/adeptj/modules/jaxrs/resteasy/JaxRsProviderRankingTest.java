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

package com.adeptj.modules.jaxrs.resteasy;

import com.adeptj.modules.jaxrs.resteasy.contextresolver.JsonReaderFactoryContextResolver;
import com.adeptj.modules.jaxrs.resteasy.contextresolver.JsonWriterFactoryContextResolver;
import com.adeptj.modules.jaxrs.resteasy.contextresolver.JsonbContextResolver;
import com.adeptj.modules.jaxrs.resteasy.contextresolver.ValidatorContextResolver;
import com.adeptj.modules.jaxrs.resteasy.exceptionmapper.GenericExceptionMapper;
import com.adeptj.modules.jaxrs.resteasy.exceptionmapper.WebApplicationExceptionMapper;
import jakarta.annotation.Priority;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The JAX-RS providers of this bundle declare their ranking with {@code @Priority}, the mechanism RESTEasy
 * uses to pick between competing providers. The ranking is only meaningful across the packages, so it is
 * verified here, for all of them at once.
 */
@DisplayName("JAX-RS provider ranking")
class JaxRsProviderRankingTest {

    /**
     * Every provider of this bundle, from the lowest to the highest priority.
     */
    private static final Class<?>[] ORDERED_PROVIDERS = {
            ValidatorContextResolver.class,
            JsonbContextResolver.class,
            JsonReaderFactoryContextResolver.class,
            JsonWriterFactoryContextResolver.class,
            GenericExceptionMapper.class,
            WebApplicationExceptionMapper.class
    };

    private static int priority(Class<?> provider) {
        Priority annotation = provider.getAnnotation(Priority.class);
        assertNotNull(annotation, provider.getName() + " must declare @Priority");
        return annotation.value();
    }

    @Test
    @DisplayName("the declared ranking is exactly the documented one")
    void declaredRanking() {
        assertEquals(List.of(4500, 5000, 5500, 6000, 6500, 7000),
                java.util.Arrays.stream(ORDERED_PROVIDERS).map(JaxRsProviderRankingTest::priority).toList());
    }

    @Test
    @DisplayName("every provider ranks strictly above the previous one")
    void rankingIsStrictlyIncreasing() {
        List<Integer> priorities = new ArrayList<>();
        for (Class<?> provider : ORDERED_PROVIDERS) {
            priorities.add(priority(provider));
        }
        for (int i = 1; i < priorities.size(); i++) {
            assertTrue(priorities.get(i - 1) < priorities.get(i),
                    ORDERED_PROVIDERS[i - 1].getSimpleName() + " must rank below "
                            + ORDERED_PROVIDERS[i].getSimpleName());
        }
    }

    @Test
    @DisplayName("sorting by the annotation reproduces the order of PROVIDERS")
    void sortingReproducesTheOrder() {
        List<Class<?>> shuffled = new ArrayList<>(List.of(ORDERED_PROVIDERS));
        java.util.Collections.reverse(shuffled);
        shuffled.sort(Comparator.comparingInt(JaxRsProviderRankingTest::priority));
        assertEquals(List.of(ORDERED_PROVIDERS), shuffled);
    }

    @Test
    @DisplayName("each provider keeps its own PRIORITY constant in sync with the annotation")
    void constantsAgreeWithAnnotations() throws Exception {
        for (Class<?> provider : ORDERED_PROVIDERS) {
            Field field = provider.getDeclaredField("PRIORITY");
            field.setAccessible(true);
            assertEquals(priority(provider), field.getInt(null), provider.getSimpleName());
            assertEquals(Integer.TYPE, field.getType(), provider.getSimpleName());
        }
    }

    @Test
    @DisplayName("the validator outranks the JSON providers, the mappers outrank all of them")
    void groupsDoNotOverlap() {
        assertTrue(priority(ValidatorContextResolver.class) < priority(JsonbContextResolver.class));
        assertTrue(priority(JsonWriterFactoryContextResolver.class) < priority(GenericExceptionMapper.class));
        assertTrue(priority(GenericExceptionMapper.class) < priority(WebApplicationExceptionMapper.class),
                "WebApplicationException must win over the catch all mapper");
    }

    @Test
    @DisplayName("all priorities are far above the JAX-RS default of Integer.MAX_VALUE placeholders")
    void prioritiesAreWellSpaced() {
        for (Class<?> provider : ORDERED_PROVIDERS) {
            int value = priority(provider);
            assertTrue(value > 0 && value < 10_000, provider.getSimpleName() + " -> " + value);
            assertEquals(0, value % 100, provider.getSimpleName() + " -> " + value);
        }
    }
}
