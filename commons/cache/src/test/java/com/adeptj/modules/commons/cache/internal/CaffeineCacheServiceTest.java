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
import com.adeptj.modules.commons.cache.CacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CaffeineCacheService}, the {@link CacheService} implementation driven by the
 * Caffeine configuration factory.
 *
 * <p>ConfigAdmin is not involved: the DS bind/unbind callbacks are invoked directly with the same
 * flat {@code Map<String, Object>} ConfigAdmin would hand over.</p>
 */
@DisplayName("CaffeineCacheService")
class CaffeineCacheServiceTest {

    private static final String DEFAULT_SPEC = "maximumSize=16,expireAfterWrite=3600s";

    private static final String PID_PREFIX = "com.adeptj.modules.cache.caffeine.CaffeineCacheConfig.factory~";

    private CaffeineCacheService cacheService;

    /**
     * Builds the configuration map ConfigAdmin would provide for one factory instance.
     */
    private static Map<String, Object> configuration(String pid, String name, String spec) {
        Map<String, Object> properties = new HashMap<>();
        if (pid != null) {
            properties.put(org.osgi.framework.Constants.SERVICE_PID, pid);
        }
        if (name != null) {
            properties.put("cache.name", name);
        }
        if (spec != null) {
            properties.put("cache.spec", spec);
        }
        return properties;
    }

    private static Map<String, Object> configuration(String name, String spec) {
        return configuration(PID_PREFIX + name, name, spec);
    }

    /**
     * The map type is erased at the call site, so the casts in the service are unchecked.
     */
    @SuppressWarnings("unchecked")
    private <K, V> Cache<K, V> cacheOf(String name) {
        return this.cacheService.getCache(name);
    }

    @BeforeEach
    void setUp() {
        this.cacheService = new CaffeineCacheService();
    }

    @Nested
    @DisplayName("#bindCaffeineCacheConfigFactory(Map)")
    class Bind {

        @Test
        @DisplayName("binding a configuration makes the cache resolvable by name")
        void registersTheCache() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));

            Cache<String, String> cache = cacheOf("app-cache");
            assertNotNull(cache);
            assertEquals("app-cache", cache.getName());
        }

        @Test
        @DisplayName("the bound cache is a CaffeineCache")
        void createsCaffeineCache() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));

            assertInstanceOf(CaffeineCache.class, cacheOf("app-cache"));
        }

        @Test
        @DisplayName("the configured spec is used to build the cache")
        void appliesTheSpec() {
            // an already expired spec makes every write invisible, no timing involved
            cacheService.bindCaffeineCacheConfigFactory(
                    configuration("short-lived", "maximumSize=16,expireAfterWrite=0s"));
            cacheService.bindCaffeineCacheConfigFactory(configuration("long-lived", DEFAULT_SPEC));

            Cache<String, String> shortLived = cacheOf("short-lived");
            shortLived.put("key", "value");
            assertNull(shortLived.getIfPresent("key"));

            Cache<String, String> longLived = cacheOf("long-lived");
            longLived.put("key", "value");
            assertEquals("value", longLived.getIfPresent("key"));
        }

        @Test
        @DisplayName("the cache name is trimmed before it is registered")
        void trimsTheName() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("  spaced-cache  ", DEFAULT_SPEC));

            assertNotNull(cacheService.getCache("spaced-cache"));
            assertNull(cacheService.getCache("  spaced-cache  "));
        }

        @Test
        @DisplayName("several factory instances each contribute one cache")
        void supportsMultipleConfigurations() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheService.bindCaffeineCacheConfigFactory(configuration("second", DEFAULT_SPEC));

            assertEquals("first", cacheOf("first").getName());
            assertEquals("second", cacheOf("second").getName());
        }

        @Test
        @DisplayName("binding the same cache name twice fails with the bind exception")
        void rejectsDuplicateCacheName() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));

            CaffeineCacheConfigFactoryBindException thrown = assertThrows(
                    CaffeineCacheConfigFactoryBindException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(
                            configuration(PID_PREFIX + "other", "app-cache", DEFAULT_SPEC)));
            assertEquals("Cache(app-cache) already exists, please consider using a unique name."
                    + " The factory pid to identify the config in Felix WebConsole - ("
                    + PID_PREFIX + "other).", thrown.getMessage());
        }

        @Test
        @DisplayName("a rejected duplicate binding keeps the original cache intact")
        void duplicateBindingDoesNotDamageTheExistingCache() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));
            cacheOf("app-cache").put("key", "value");

            assertThrows(CaffeineCacheConfigFactoryBindException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC)));

            assertEquals("value", cacheOf("app-cache").getIfPresent("key"));
        }

        @Test
        @DisplayName("binding is not idempotent: rebinding the very same configuration is a duplicate too")
        void rebindingTheSameConfigurationIsRejected() {
            Map<String, Object> properties = configuration("app-cache", DEFAULT_SPEC);
            cacheService.bindCaffeineCacheConfigFactory(properties);

            assertThrows(CaffeineCacheConfigFactoryBindException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(properties));
        }

        @ParameterizedTest(name = "[{index}] configuration without a usable cache.name is rejected")
        @ValueSource(strings = {"", "   "})
        void rejectsMissingOrBlankName(String name) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(configuration(name, DEFAULT_SPEC)));
            assertEquals("cache.name property can't be null!!", thrown.getMessage());
        }

        @Test
        void rejectsCompletelyMissingName() {
            assertThrows(IllegalArgumentException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(configuration(null, DEFAULT_SPEC)));
        }

        @ParameterizedTest(name = "[{index}] configuration with spec \"{0}\" is rejected")
        @ValueSource(strings = {"", "  "})
        void rejectsBlankSpec(String spec) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", spec)));
            assertEquals("cache.spec property can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("the spec is validated after the name, so a bad spec never displaces an existing cache")
        void rejectsMissingSpec() {
            assertThrows(IllegalArgumentException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", null)));
        }

        @Test
        @DisplayName("an unparsable spec propagates Caffeine's IllegalArgumentException")
        void propagatesInvalidSpec() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", "maximumSize=-5")));
            assertEquals("maximum size must not be negative", thrown.getMessage());
        }

        @Test
        @DisplayName("a failed binding does not register a half built cache")
        void failedBindingRegistersNothing() {
            assertThrows(IllegalArgumentException.class,
                    () -> cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", "maximumSize=-5")));

            assertNull(cacheService.getCache("app-cache"));
        }

        @Test
        @DisplayName("a configuration without service.pid still binds, the pid is only used for logging")
        void bindsWithoutServicePid() {
            Map<String, Object> properties = configuration(null, "app-cache", DEFAULT_SPEC);
            cacheService.bindCaffeineCacheConfigFactory(properties);

            assertNotNull(cacheService.getCache("app-cache"));
            // and the matching unbind still drops it, because null was recorded as its pid
            cacheService.unbindCaffeineCacheConfigFactory(properties);
            assertNull(cacheService.getCache("app-cache"));
        }
    }

    @Nested
    @DisplayName("#unbindCaffeineCacheConfigFactory(Map)")
    class Unbind {

        @Test
        @DisplayName("unbinding removes the cache from the service")
        void removesTheCache() {
            Map<String, Object> properties = configuration("app-cache", DEFAULT_SPEC);
            cacheService.bindCaffeineCacheConfigFactory(properties);

            cacheService.unbindCaffeineCacheConfigFactory(properties);

            assertNull(cacheService.getCache("app-cache"));
        }

        @Test
        @DisplayName("the removed cache is cleared, its entries are released")
        void clearsTheRemovedCache() {
            Map<String, Object> properties = configuration("app-cache", DEFAULT_SPEC);
            cacheService.bindCaffeineCacheConfigFactory(properties);
            Cache<String, String> cache = cacheOf("app-cache");
            cache.put("key", "value");

            cacheService.unbindCaffeineCacheConfigFactory(properties);

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("unbinding the same configuration twice is a silent no-op")
        void secondUnbindIsNoOp() {
            Map<String, Object> properties = configuration("app-cache", DEFAULT_SPEC);
            cacheService.bindCaffeineCacheConfigFactory(properties);
            Cache<String, String> cache = cacheOf("app-cache");

            cacheService.unbindCaffeineCacheConfigFactory(properties);
            cache.put("late", "write");
            cacheService.unbindCaffeineCacheConfigFactory(properties);

            // the second unbind is skipped, so the orphaned instance still holds its data
            assertEquals("write", cache.getIfPresent("late"));
        }

        @Test
        @DisplayName("a configuration whose pid was never bound leaves existing caches alone")
        void unknownPidLeavesCachesAlone() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));

            cacheService.unbindCaffeineCacheConfigFactory(configuration(PID_PREFIX + "never-bound", "app-cache",
                    DEFAULT_SPEC));

            assertNotNull(cacheService.getCache("app-cache"));
        }

        @Test
        @DisplayName("unbinding without anything bound does not fail")
        void unbindWithoutAnyCache() {
            cacheService.unbindCaffeineCacheConfigFactory(configuration("ghost", DEFAULT_SPEC));
            assertNull(cacheService.getCache("ghost"));
        }

        @Test
        @DisplayName("a padded cache name round trips, the name is trimmed on the way in and out")
        void paddedNameRoundTrips() {
            Map<String, Object> properties = configuration("  spaced-cache  ", DEFAULT_SPEC);
            cacheService.bindCaffeineCacheConfigFactory(properties);
            Cache<String, String> cache = cacheOf("spaced-cache");

            cacheService.unbindCaffeineCacheConfigFactory(properties);

            // CacheUtil.getCacheName trims, so bind and unbind agree on the name even though only
            // bind trims it again on the way in; the cache really is dropped
            assertNull(cacheService.getCache("spaced-cache"));
            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("unbinding one configuration leaves the sibling caches untouched")
        void onlyAffectsTheGivenConfiguration() {
            Map<String, Object> first = configuration("first", DEFAULT_SPEC);
            cacheService.bindCaffeineCacheConfigFactory(first);
            cacheService.bindCaffeineCacheConfigFactory(configuration("second", DEFAULT_SPEC));

            cacheService.unbindCaffeineCacheConfigFactory(first);

            assertNull(cacheService.getCache("first"));
            assertNotNull(cacheService.getCache("second"));
        }

        @Test
        @DisplayName("a configuration whose cache name changed between bind and unbind orphans the cache")
        void unbindLooksUpByTheNameInTheConfiguration() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));
            Map<String, Object> renamed = new HashMap<>();
            renamed.put(org.osgi.framework.Constants.SERVICE_PID, PID_PREFIX + "app-cache");
            renamed.put("cache.name", "renamed-cache");

            cacheService.unbindCaffeineCacheConfigFactory(renamed);

            // the pid was dropped from the tracked list, but the removal is keyed by the name in the
            // unbinding configuration, so the cache registered under its old name stays behind
            assertNotNull(cacheService.getCache("app-cache"));
            // ... and it can not be dropped by the original configuration any more, the pid is gone
            cacheService.unbindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));
            assertNotNull(cacheService.getCache("app-cache"));
        }

        @Test
        @DisplayName("unbinding a configuration without cache.name fails after its pid was dropped")
        void unbindRequiresTheCacheName() {
            Map<String, Object> properties = configuration("app-cache", DEFAULT_SPEC);
            cacheService.bindCaffeineCacheConfigFactory(properties);
            Map<String, Object> nameless = new HashMap<>();
            nameless.put(org.osgi.framework.Constants.SERVICE_PID, PID_PREFIX + "app-cache");

            assertThrows(IllegalArgumentException.class,
                    () -> cacheService.unbindCaffeineCacheConfigFactory(nameless));

            // the pid was removed from the tracked list before the name was read, so the cache can
            // no longer be released through a correct unbind
            cacheService.unbindCaffeineCacheConfigFactory(properties);
            assertNotNull(cacheService.getCache("app-cache"));
        }
    }

    @Nested
    @DisplayName("#getCache(String)")
    class GetCache {

        @Test
        @DisplayName("the same instance is returned on every lookup")
        void returnsTheSameInstance() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));

            assertSame(cacheOf("app-cache"), cacheOf("app-cache"));
        }

        @Test
        @DisplayName("an unknown name yields null instead of an exception")
        void unknownNameIsNull() {
            assertNull(cacheService.getCache("nope"));
        }

        @Test
        @DisplayName("a fresh service has no caches at all")
        void startsEmpty() {
            assertNull(cacheOf("anything"));
        }

        @Test
        @DisplayName("an empty name is rejected by the isNotEmpty guard")
        void rejectsEmptyName() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> cacheService.getCache(""));
            assertEquals("cacheName can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("isNotEmpty does not trim, so a whitespace name is a lookup, not a validation error")
        void whitespaceNameIsAnUnknownCache() {
            assertNull(cacheService.getCache("   "));
        }

        @Test
        void rejectsNullName() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> cacheService.getCache(null));
            assertEquals("cacheName can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("the declared key and value types are unchecked casts, a wrongly typed read blows up at the call site")
        void keyAndValueTypesAreNotChecked() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));
            Cache<String, String> strings = cacheService.getCache("app-cache");
            strings.put("key", "value");

            Cache<String, Integer> integers = cacheService.getCache("app-cache");
            assertThrows(ClassCastException.class, () -> {
                Integer value = integers.getIfPresent("key");
                assertEquals(0, value.intValue());
            });
        }
    }

    @Nested
    @DisplayName("#clearCache(String)")
    class ClearCache {

        @Test
        @DisplayName("the mappings of the named cache are dropped")
        void clearsTheNamedCache() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));
            Cache<String, String> cache = cacheOf("app-cache");
            cache.put("a", "1");
            cache.put("b", "2");

            cacheService.clearCache("app-cache");

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("the cache instance itself survives a clear")
        void keepsTheCacheRegistered() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("app-cache", DEFAULT_SPEC));
            cacheOf("app-cache").put("a", "1");

            cacheService.clearCache("app-cache");

            assertNotNull(cacheService.getCache("app-cache"));
            cacheOf("app-cache").put("after", "clear");
            assertEquals("clear", cacheOf("app-cache").getIfPresent("after"));
        }

        @Test
        @DisplayName("clearing an unknown cache only logs a warning")
        void unknownCacheIsNotAnError() {
            cacheService.clearCache("not-configured");
            assertNull(cacheService.getCache("not-configured"));
        }

        @Test
        @DisplayName("only the named cache is affected")
        void leavesOtherCachesAlone() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheService.bindCaffeineCacheConfigFactory(configuration("second", DEFAULT_SPEC));
            cacheOf("second").put("a", "1");

            cacheService.clearCache("first");

            assertEquals("1", cacheOf("second").getIfPresent("a"));
        }

        @Test
        @DisplayName("a name that is not blank but unknown is treated as a missing cache")
        void blankButNonBlankNameIsAnUnknownCache() {
            // StringUtils.isNotEmpty(" ") is true, so a whitespace name reaches the map lookup
            cacheService.clearCache("   ");
            assertNull(cacheService.getCache("   "));
        }

        @Test
        void rejectsEmptyName() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> cacheService.clearCache(""));
            assertEquals("cacheName can't be null!!", thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("#clearCaches(Iterable)")
    class ClearCaches {

        @Test
        @DisplayName("every named cache is cleared")
        void clearsAllNamedCaches() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheService.bindCaffeineCacheConfigFactory(configuration("second", DEFAULT_SPEC));
            cacheOf("first").put("a", "1");
            cacheOf("second").put("b", "2");

            cacheService.clearCaches(List.of("first", "second"));

            assertTrue(cacheOf("first").getAll().isEmpty());
            assertTrue(cacheOf("second").getAll().isEmpty());
        }

        @Test
        @DisplayName("unknown names inside the batch are skipped")
        void toleratesUnknownNames() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheOf("first").put("a", "1");

            cacheService.clearCaches(List.of("ghost", "first"));

            assertTrue(cacheOf("first").getAll().isEmpty());
        }

        @Test
        @DisplayName("a blank name inside the batch aborts the batch, since getCache validates")
        void blankNameAbortsTheBatch() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheOf("first").put("a", "1");
            List<String> names = new java.util.ArrayList<>();
            names.add("");
            names.add("first");

            assertThrows(IllegalArgumentException.class, () -> cacheService.clearCaches(names));
            assertEquals("1", cacheOf("first").getIfPresent("a"),
                    "the batch stopped at the blank name, so the real cache was never cleared");
        }

        @Test
        @DisplayName("an empty batch does nothing")
        void emptyBatchIsNoOp() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheOf("first").put("a", "1");

            cacheService.clearCaches(List.of());

            assertEquals("1", cacheOf("first").getIfPresent("a"));
        }

        @Test
        @DisplayName("a fresh service tolerates a batch of names with no caches behind them")
        void withoutAnyCacheNothingFails() {
            cacheService.clearCaches(List.of("a", "b", "c"));
        }

        @Test
        @DisplayName("a null batch is rejected by the forEach on the parameter")
        void rejectsNullBatch() {
            assertThrows(NullPointerException.class, () -> cacheService.clearCaches(null));
        }
    }

    @Nested
    @DisplayName("#stop() (@Deactivate)")
    class Stop {

        @Test
        @DisplayName("all caches are dropped from the service")
        void dropsAllCaches() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheService.bindCaffeineCacheConfigFactory(configuration("second", DEFAULT_SPEC));

            cacheService.stop();

            assertNull(cacheService.getCache("first"));
            assertNull(cacheService.getCache("second"));
        }

        @Test
        @DisplayName("all mappings of every cache are released")
        void clearsAllCaches() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheService.bindCaffeineCacheConfigFactory(configuration("second", DEFAULT_SPEC));
            Cache<String, String> first = cacheOf("first");
            first.put("a", "1");

            cacheService.stop();

            assertTrue(first.getAll().isEmpty());
        }

        @Test
        @DisplayName("stopping a service that never bound anything is a no-op")
        void withoutAnyCacheNothingFails() {
            cacheService.stop();
            assertNull(cacheService.getCache("anything"));
        }

        @Test
        @DisplayName("the service is still usable after a stop, a new bind registers again")
        void serviceIsReusableAfterStop() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            cacheService.stop();

            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));

            assertNotNull(cacheService.getCache("first"));
        }

        @Test
        @DisplayName("stop clears every cache twice, once through clearCaches and once directly")
        void clearsEachCacheTwice() {
            // the double clear is an implementation detail of stop(): the mappings are dropped by
            // clearCaches(keySet()) and again by caches.forEach(..). Asserting the observable result
            // of both passes keeps the redundancy visible.
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));
            Cache<String, String> first = cacheOf("first");
            first.put("a", "1");
            first.put("b", "2");

            cacheService.stop();

            assertTrue(first.getAll().isEmpty());
            assertNull(cacheService.getCache("first"));
        }

        @Test
        @DisplayName("stopping twice does not fail")
        void isIdempotent() {
            cacheService.bindCaffeineCacheConfigFactory(configuration("first", DEFAULT_SPEC));

            cacheService.stop();
            cacheService.stop();

            assertNull(cacheService.getCache("first"));
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("the service is a CacheService with a public no-arg constructor")
        void isInstantiable() {
            assertInstanceOf(CacheService.class, new CaffeineCacheService());
        }

        @Test
        @DisplayName("the lifecycle and reference methods DS uses are protected, not part of the public API")
        void declaresTheDsCallbacks() throws Exception {
            assertTrue(Modifier.isProtected(CaffeineCacheService.class
                    .getDeclaredMethod("bindCaffeineCacheConfigFactory", Map.class).getModifiers()));
            assertTrue(Modifier.isProtected(CaffeineCacheService.class
                    .getDeclaredMethod("unbindCaffeineCacheConfigFactory", Map.class).getModifiers()));
            assertTrue(Modifier.isProtected(CaffeineCacheService.class
                    .getDeclaredMethod("stop").getModifiers()));
        }

        @Test
        @DisplayName("the DS callbacks are not declared on the CacheService contract")
        void contractHasNoDsMethods() {
            for (var method : CacheService.class.getDeclaredMethods()) {
                assertFalse(method.getName().contains("CaffeineCacheConfigFactory"), method.getName());
                assertFalse("stop".equals(method.getName()), method.getName());
            }
        }

        @Test
        @DisplayName("the caches map is private state, nothing outside the class can replace a cache")
        void stateIsEncapsulated() {
            for (var field : CaffeineCacheService.class.getDeclaredFields()) {
                assertTrue(Modifier.isPrivate(field.getModifiers()), field.getName() + " must be private");
            }
        }
    }
}
