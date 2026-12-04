/*
###############################################################################
#                                                                             #
#    Copyright 2016-2024, AdeptJ (http://adeptj.com)                          #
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

package com.adeptj.modules.commons.cache.internal;

import com.adeptj.modules.commons.cache.Cache;
import com.adeptj.modules.commons.cache.CacheUtil;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CaffeineCacheConfigFactory}.
 *
 * <p>The class is a declarative metatype factory: its only runtime visible content is the
 * configuration attribute defaults, which bnd turns into the OCD Felix ConfigAdmin exposes. Note
 * that the DS and metatype annotations themselves have {@code CLASS} retention, so they are read by
 * bnd from the class file and are deliberately not asserted here - they are invisible to runtime
 * reflection. Annotation member <em>default values</em> are readable and are the contract between
 * the WebConsole form, the configuration map and {@link CacheUtil}.</p>
 */
@DisplayName("CaffeineCacheConfigFactory")
class CaffeineCacheConfigFactoryTest {

    private static final String EXPECTED_PID = "com.adeptj.modules.cache.caffeine.CaffeineCacheConfig.factory";

    private static final String DEFAULT_SPEC = "maximumSize=16,expireAfterWrite=3600s";

    private static Method attribute(String name) throws NoSuchMethodException {
        return CaffeineCacheConfigFactory.CaffeineCacheConfig.class.getDeclaredMethod(name);
    }

    /**
     * OSGi metatype convention: the attribute id is the member name with underscores replaced by
     * dots.
     */
    private static String attributeId(Method attribute) {
        return attribute.getName().replace('_', '.');
    }

    @Nested
    @DisplayName("the factory component")
    class FactoryComponent {

        @Test
        @DisplayName("is publicly instantiable with a no-arg constructor")
        void isInstantiable() {
            assertNotNull(new CaffeineCacheConfigFactory());
        }

        @Test
        @DisplayName("carries no instance state and no behaviour beyond the configuration declaration")
        void isStateless() {
            // the only declared field is the PID constant used by the component annotation
            var fields = CaffeineCacheConfigFactory.class.getDeclaredFields();
            assertEquals(1, fields.length);
            assertEquals("PID", fields[0].getName());
            assertTrue(Modifier.isStatic(fields[0].getModifiers()));
            assertTrue(Modifier.isFinal(fields[0].getModifiers()));
            assertEquals(0, CaffeineCacheConfigFactory.class.getDeclaredMethods().length);
            var constructors = CaffeineCacheConfigFactory.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertTrue(Modifier.isPublic(constructors[0].getModifiers()));
            assertEquals(0, constructors[0].getParameterCount());
        }

        @Test
        @DisplayName("the factory PID is the component name administrators see in the WebConsole")
        void declaresTheFactoryPid() {
            assertEquals(EXPECTED_PID, CaffeineCacheConfigFactory.PID);
        }

        @Test
        @DisplayName("the PID is a valid reverse domain identifier and not empty")
        void pidIsWellFormed() {
            assertTrue(CaffeineCacheConfigFactory.PID.startsWith("com.adeptj.modules."));
            assertFalse(CaffeineCacheConfigFactory.PID.contains(" "));
            assertTrue(CaffeineCacheConfigFactory.PID.length() < 255);
        }

        @Test
        @DisplayName("the nested configuration type is a public annotation")
        void configurationIsAnAnnotation() {
            Class<?> ocd = CaffeineCacheConfigFactory.CaffeineCacheConfig.class;
            assertTrue(ocd.isAnnotation());
            assertTrue(ocd.isInterface());
            assertTrue(Modifier.isPublic(ocd.getModifiers()));
            assertTrue(Modifier.isStatic(ocd.getModifiers()), "it is nested in the factory class");
        }
    }

    @Nested
    @DisplayName("the CaffeineCacheConfig attributes")
    class CacheConfigAttributes {

        @Test
        @DisplayName("declares the cache name, the cache spec and the WebConsole name hint")
        void declaresThreeAttributes() {
            assertArrayEquals(
                    new String[]{"cache_name", "cache_spec", "webconsole_configurationFactory_nameHint"},
                    Arrays.stream(CaffeineCacheConfigFactory.CaffeineCacheConfig.class.getDeclaredMethods())
                            .map(Method::getName)
                            .sorted()
                            .toArray(String[]::new));
        }

        @Test
        @DisplayName("every attribute is a String valued member")
        void everyAttributeIsAString() {
            Arrays.stream(CaffeineCacheConfigFactory.CaffeineCacheConfig.class.getDeclaredMethods())
                    .forEach(attribute -> assertEquals(String.class, attribute.getReturnType(),
                            attribute.getName() + " must be a single String"));
        }

        @Test
        @DisplayName("cache.name has no default, an administrator has to provide it")
        void cacheNameHasNoDefault() throws Exception {
            assertNull(attribute("cache_name").getDefaultValue());
        }

        @Test
        @DisplayName("cache.spec defaults to 16 entries kept for one hour")
        void cacheSpecHasADefault() throws Exception {
            assertEquals(DEFAULT_SPEC, attribute("cache_spec").getDefaultValue());
        }

        @Test
        @DisplayName("the default spec is a valid Caffeine spec with exactly the documented policy")
        void defaultSpecIsAValidCaffeineSpec() {
            com.github.benmanes.caffeine.cache.Cache<String, String> caffeine =
                    assertDoesNotThrow(() -> Caffeine.from(DEFAULT_SPEC).build());

            assertEquals(16L, caffeine.policy().eviction().orElseThrow().getMaximum());
            assertEquals(Duration.ofHours(1), caffeine.policy().expireAfterWrite().orElseThrow().getExpiresAfter());
            assertFalse(caffeine.policy().expireAfterAccess().isPresent());
            assertFalse(caffeine.policy().refreshAfterWrite().isPresent());
        }

        @Test
        @DisplayName("the default spec really produces a cache that retains values")
        void defaultSpecProducesAWorkingCache() {
            CaffeineCache<String, String> cache = new CaffeineCache<>("default-spec", DEFAULT_SPEC);
            cache.put("key", "value");

            assertEquals("value", cache.getIfPresent("key"));
            assertEquals("value", cache.get("key", key -> "must-not-be-loaded"));
        }

        @Test
        @DisplayName("the WebConsole name hint interpolates both attributes")
        void declaresTheNameHint() throws Exception {
            assertEquals("Caffeine Cache ({cache.name}: {cache.spec})",
                    attribute("webconsole_configurationFactory_nameHint").getDefaultValue());
        }

        @Test
        @DisplayName("the attribute ids are the very keys CacheUtil reads from the configuration map")
        void attributeIdsMatchTheKeysCacheUtilReads() throws Exception {
            Map<String, Object> properties = new HashMap<>();
            properties.put(attributeId(attribute("cache_name")), "sample-cache");
            properties.put(attributeId(attribute("cache_spec")), "maximumSize=5");

            assertEquals("sample-cache", CacheUtil.getCacheName(properties));
            assertEquals("maximumSize=5", CacheUtil.getCacheSpec(properties));
        }

        @Test
        @DisplayName("a configuration built from the defaults binds a working cache to the service")
        void defaultsProduceABindableConfiguration() throws Exception {
            CaffeineCacheService service = new CaffeineCacheService();
            Map<String, Object> properties = new HashMap<>();
            properties.put(org.osgi.framework.Constants.SERVICE_PID, EXPECTED_PID + "~default");
            properties.put(attributeId(attribute("cache_name")), "default-configured");
            properties.put(attributeId(attribute("cache_spec")), (String) attribute("cache_spec").getDefaultValue());

            service.bindCaffeineCacheConfigFactory(properties);

            Cache<String, String> cache = service.getCache("default-configured");
            assertNotNull(cache);
            assertSame(CaffeineCache.class, cache.getClass());
            cache.put("key", "value");
            assertEquals("value", cache.getIfPresent("key"));
        }
    }
}
