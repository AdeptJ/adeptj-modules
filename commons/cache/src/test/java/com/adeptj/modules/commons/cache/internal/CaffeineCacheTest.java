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
import com.github.benmanes.caffeine.cache.Caffeine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CaffeineCache}, the Caffeine backed {@link Cache} implementation.
 *
 * <p>All expiry behaviour is exercised through the Caffeine <em>spec string</em> rather than the
 * wall clock: {@code expireAfterWrite=0s} produces a cache whose entries are already expired when
 * they are read back, which makes the expired-entry assertions deterministic without any sleep or
 * busy waiting. Nothing in these tests waits for Caffeine's background maintenance either - size
 * based eviction is asynchronous and approximate in Caffeine, so no test asserts on the number of
 * entries that survive eviction.</p>
 */
@DisplayName("CaffeineCache")
class CaffeineCacheTest {

    /**
     * The default spec shipped with the OSGi configuration factory (see {@link CaffeineCacheConfigFactory}).
     */
    private static final String DEFAULT_SPEC = "maximumSize=16,expireAfterWrite=3600s";

    /**
     * A spec whose entries are expired the instant they are written. This is the deterministic
     * stand-in for "the entry has expired" used by the expiry tests.
     */
    private static final String ALREADY_EXPIRED_SPEC = "maximumSize=16,expireAfterWrite=0s";

    private static CaffeineCache<String, String> cache(String spec) {
        return new CaffeineCache<>("test-cache", spec);
    }

    private static CaffeineCache<String, String> cache() {
        return cache(DEFAULT_SPEC);
    }

    @Nested
    @DisplayName("#getName()")
    class GetName {

        @Test
        void returnsTheNameGivenAtConstruction() {
            assertEquals("session-cache", new CaffeineCache<String, String>("session-cache", DEFAULT_SPEC).getName());
        }

        @Test
        @DisplayName("the name is stable across mutations")
        void nameIsStable() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.clear();
            assertEquals("test-cache", cache.getName());
        }

        @Test
        @DisplayName("the name is not validated, even an empty one is kept verbatim")
        void nameIsNotValidated() {
            assertEquals("", new CaffeineCache<String, String>("", DEFAULT_SPEC).getName());
        }
    }

    @Nested
    @DisplayName("#get(K, Function)")
    class Get {

        @Test
        @DisplayName("an absent key is loaded and the loaded value is returned")
        void loadsAbsentKey() {
            assertEquals("loaded:alpha", cache().get("alpha", key -> "loaded:" + key));
        }

        @Test
        @DisplayName("the loader runs once, subsequent calls are served from the cache")
        void loaderRunsOnlyOnce() {
            CaffeineCache<String, String> cache = cache();
            AtomicInteger invocations = new AtomicInteger();
            Function<String, String> loader = key -> {
                invocations.incrementAndGet();
                return "value";
            };

            assertEquals("value", cache.get("alpha", loader));
            assertEquals("value", cache.get("alpha", loader));
            assertEquals("value", cache.get("alpha", loader));

            assertEquals(1, invocations.get());
        }

        @Test
        @DisplayName("the loaded value is visible to every other read path")
        void loadedValueIsCached() {
            CaffeineCache<String, String> cache = cache();
            cache.get("alpha", key -> "value");

            assertEquals("value", cache.getIfPresent("alpha"));
            assertEquals(Map.of("alpha", "value"), cache.getAllPresent(List.of("alpha")));
        }

        @Test
        @DisplayName("an existing value is never replaced by the loader")
        void existingValueWins() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "stored");

            assertEquals("stored", cache.get("alpha", key -> "loaded"));
            assertEquals("stored", cache.getIfPresent("alpha"));
        }

        @Test
        @DisplayName("a loader returning null yields null and stores nothing")
        void nullFromLoaderIsNotCached() {
            CaffeineCache<String, String> cache = cache();
            AtomicInteger invocations = new AtomicInteger();
            Function<String, String> loader = key -> {
                invocations.incrementAndGet();
                return null;
            };

            assertNull(cache.get("alpha", loader));
            assertNull(cache.get("alpha", loader));
            assertNull(cache.getIfPresent("alpha"));
            assertEquals(2, invocations.get(), "nothing was cached, so the loader must run again");
        }

        @Test
        @DisplayName("a loader exception is propagated to the caller unchanged")
        void propagatesLoaderFailure() {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> cache().get("alpha", key -> {
                        throw new IllegalStateException("datastore unavailable");
                    }));
            assertEquals("datastore unavailable", thrown.getMessage());
        }

        @Test
        @DisplayName("a runtime exception of any type is propagated unchanged, not wrapped")
        void propagatesAnyLoaderFailureType() {
            assertThrows(UnsupportedOperationException.class,
                    () -> cache().get("alpha", key -> {
                        throw new UnsupportedOperationException("nope");
                    }));
        }

        @Test
        @DisplayName("after a failure the key can still be loaded successfully")
        void failedLoadLeavesNoTrace() {
            CaffeineCache<String, String> cache = cache();
            assertThrows(IllegalStateException.class, () -> cache.get("alpha", key -> {
                throw new IllegalStateException("boom");
            }));

            assertEquals("fine", cache.get("alpha", key -> "fine"));
        }

        @Test
        @DisplayName("a null key is rejected by Caffeine with NPE")
        void rejectsNullKey() {
            assertThrows(NullPointerException.class, () -> cache().get(null, key -> "value"));
        }

        @Test
        @DisplayName("each key gets its own mapping")
        void keysAreIndependent() {
            CaffeineCache<String, String> cache = cache();
            assertEquals("a-value", cache.get("a", key -> key + "-value"));
            assertEquals("b-value", cache.get("b", key -> key + "-value"));
            assertEquals(2, cache.getAll().keySet().size());
        }

        @Test
        @DisplayName("with an already expired spec every call goes to the loader")
        void expiredEntriesAlwaysReload() {
            CaffeineCache<String, String> cache = cache(ALREADY_EXPIRED_SPEC);
            AtomicInteger invocations = new AtomicInteger();
            Function<String, String> loader = key -> "value-" + invocations.incrementAndGet();

            assertEquals("value-1", cache.get("alpha", loader));
            assertEquals("value-2", cache.get("alpha", loader));
            assertEquals(2, invocations.get());
        }
    }

    @Nested
    @DisplayName("#getIfPresent(K)")
    class GetIfPresent {

        @Test
        void returnsTheStoredValue() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");

            assertEquals("one", cache.getIfPresent("alpha"));
        }

        @Test
        @DisplayName("an unknown key yields null instead of an exception")
        void unknownKeyIsNull() {
            assertNull(cache().getIfPresent("no-such-key"));
        }

        @Test
        @DisplayName("an empty cache yields null")
        void emptyCacheYieldsNull() {
            assertNull(cache().getIfPresent("alpha"));
        }

        @Test
        @DisplayName("a cleared key yields null again")
        void evictedKeyIsNull() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");
            cache.evict("alpha");

            assertNull(cache.getIfPresent("alpha"));
        }

        @Test
        @DisplayName("null keys are rejected with NPE by the underlying Caffeine cache")
        void rejectsNullKey() {
            assertThrows(NullPointerException.class, () -> cache().getIfPresent(null));
        }

        @Test
        @DisplayName("keys are matched by equals, not identity")
        void usesKeyEquality() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");

            String differentInstance = new String("alpha".toCharArray());
            assertEquals("one", cache.getIfPresent(differentInstance));
        }

        @Test
        @DisplayName("an entry written with an already expired spec is never visible")
        void expiredEntryIsNull() {
            CaffeineCache<String, String> cache = cache(ALREADY_EXPIRED_SPEC);
            cache.put("alpha", "one");

            assertNull(cache.getIfPresent("alpha"));
        }
    }

    @Nested
    @DisplayName("#getAllPresent(Iterable)")
    class GetAllPresent {

        @Test
        void returnsOnlyTheKeysThatArePresent() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");

            assertEquals(Map.of("a", "1", "b", "2"), cache.getAllPresent(List.of("a", "b")));
        }

        @Test
        @DisplayName("absent keys are simply omitted from the result")
        void omitsAbsentKeys() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");

            Map<String, String> found = cache.getAllPresent(List.of("a", "missing"));
            assertEquals(1, found.size());
            assertEquals("1", found.get("a"));
        }

        @Test
        @DisplayName("an empty key list yields an empty map")
        void emptyKeysYieldEmptyMap() {
            assertTrue(cache().getAllPresent(List.of()).isEmpty());
        }

        @Test
        @DisplayName("duplicate keys collapse into a single entry")
        void duplicateKeysCollapse() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");

            Map<String, String> found = cache.getAllPresent(List.of("a", "a", "a"));
            assertEquals(Map.of("a", "1"), found);
        }

        @Test
        @DisplayName("any Iterable implementation is accepted")
        void acceptsAnyIterable() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");
            Iterable<String> onceOnly = () -> List.of("a", "b").iterator();

            assertEquals(2, cache.getAllPresent(onceOnly).size());
        }

        @Test
        @DisplayName("the returned map is unmodifiable")
        void resultIsUnmodifiable() {
            Map<String, String> found = cache().getAllPresent(List.of("a"));
            assertThrows(UnsupportedOperationException.class, () -> found.put("x", "y"));
        }

        @Test
        @DisplayName("mutating the source list after the lookup does not affect the result")
        void resultIsDetachedFromTheKeyList() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            List<String> keys = new java.util.ArrayList<>();
            keys.add("a");

            Map<String, String> found = cache.getAllPresent(keys);
            keys.clear();

            assertEquals(Map.of("a", "1"), found);
        }

        @Test
        @DisplayName("a null key list is rejected with NPE")
        void rejectsNullKeys() {
            assertThrows(NullPointerException.class, () -> cache().getAllPresent(null));
        }

        @Test
        @DisplayName("expired entries are not reported as present")
        void expiredEntriesAreNotPresent() {
            CaffeineCache<String, String> cache = cache(ALREADY_EXPIRED_SPEC);
            cache.put("a", "1");
            cache.put("b", "2");

            assertTrue(cache.getAllPresent(List.of("a", "b")).isEmpty());
        }
    }

    @Nested
    @DisplayName("#getAll()")
    class GetAll {

        @Test
        @DisplayName("an untouched cache reports no mappings")
        void startsEmpty() {
            assertTrue(cache().getAll().isEmpty());
        }

        @Test
        @DisplayName("every stored mapping is reported")
        void reportsAllMappings() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");

            assertEquals(Map.of("a", "1", "b", "2"), cache.getAll());
        }

        @Test
        @DisplayName("the returned map is a live view: later puts show up in it")
        void isALiveView() {
            CaffeineCache<String, String> cache = cache();
            Map<String, String> all = cache.getAll();
            cache.put("a", "1");

            assertEquals(Map.of("a", "1"), all);
        }

        @Test
        @DisplayName("the returned map is writable and writes reach the cache")
        void viewIsWritable() {
            CaffeineCache<String, String> cache = cache();
            cache.getAll().put("written-via-view", "value");

            assertEquals("value", cache.getIfPresent("written-via-view"));
        }

        @Test
        @DisplayName("eviction through the view removes the mapping from the cache")
        void viewRemovalEvicts() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");

            assertEquals("1", cache.getAll().remove("a"));
            assertNull(cache.getIfPresent("a"));
        }

        @Test
        @DisplayName("the view is the same object on every call")
        void viewIsStable() {
            CaffeineCache<String, String> cache = cache();
            assertSame(cache.getAll(), cache.getAll());
        }

        @Test
        @DisplayName("evicted keys disappear from the view")
        void evictedKeysLeaveTheView() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");
            cache.evictMany(List.of("a", "b"));

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("with an already expired spec nothing is served, although the map still holds the entry for maintenance")
        void expiredEntriesAreNotIterated() {
            CaffeineCache<String, String> cache = cache(ALREADY_EXPIRED_SPEC);
            cache.put("a", "1");

            Map<String, String> all = cache.getAll();
            assertFalse(all.keySet().iterator().hasNext(), all.keySet().toString());
            assertFalse(all.containsKey("a"));
            assertNull(all.get("a"));
            assertFalse(all.entrySet().iterator().hasNext());
        }
    }

    @Nested
    @DisplayName("#put(K, V)")
    class Put {

        @Test
        void storesTheMapping() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");

            assertEquals("one", cache.getIfPresent("alpha"));
        }

        @Test
        @DisplayName("an existing key is overwritten with a single surviving mapping")
        void overwritesExistingKey() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");
            cache.put("alpha", "two");

            assertEquals("two", cache.getIfPresent("alpha"));
            assertEquals(Map.of("alpha", "two"), cache.getAll());
        }

        @Test
        @DisplayName("null keys are rejected with NPE")
        void rejectsNullKey() {
            assertThrows(NullPointerException.class, () -> cache().put(null, "value"));
        }

        @Test
        @DisplayName("null values are rejected with NPE")
        void rejectsNullValue() {
            assertThrows(NullPointerException.class, () -> cache().put("alpha", null));
        }

        @Test
        @DisplayName("a failed put leaves the cache untouched")
        void failedPutStoresNothing() {
            CaffeineCache<String, String> cache = cache();
            assertThrows(NullPointerException.class, () -> cache.put(null, "value"));

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("an Integer value round trips, values are not restricted to Strings")
        void supportsArbitraryValueTypes() {
            CaffeineCache<String, Integer> cache = new CaffeineCache<>("counts", DEFAULT_SPEC);
            cache.put("hits", 0);
            cache.put("hits", 41);

            Integer loaded = cache.get("hits", key -> 42);
            assertEquals(41, loaded.intValue());
        }
    }

    @Nested
    @DisplayName("#evict(K)")
    class Evict {

        @Test
        void removesTheMapping() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");

            cache.evict("alpha");

            assertNull(cache.getIfPresent("alpha"));
            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("evicting an unknown key is a silent no-op")
        void unknownKeyIsNoOp() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");

            cache.evict("not-there");

            assertEquals("one", cache.getIfPresent("alpha"));
        }

        @Test
        @DisplayName("evicting twice is still a no-op the second time")
        void isIdempotent() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");

            cache.evict("alpha");
            cache.evict("alpha");

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("only the named key is affected")
        void leavesOtherKeysAlone() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");

            cache.evict("a");

            assertNull(cache.getIfPresent("a"));
            assertEquals("2", cache.getIfPresent("b"));
        }

        @Test
        @DisplayName("a null key is rejected with NPE")
        void rejectsNullKey() {
            assertThrows(NullPointerException.class, () -> cache().evict(null));
        }

        @Test
        @DisplayName("an evicted key can be loaded again")
        void evictedKeyIsReloadable() {
            CaffeineCache<String, String> cache = cache();
            cache.put("alpha", "one");
            cache.evict("alpha");

            assertEquals("fresh", cache.get("alpha", key -> "fresh"));
        }
    }

    @Nested
    @DisplayName("#evictMany(Iterable)")
    class EvictMany {

        @Test
        void removesEveryNamedKey() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");
            cache.put("c", "3");

            cache.evictMany(List.of("a", "c"));

            assertEquals(Map.of("b", "2"), cache.getAll());
        }

        @Test
        @DisplayName("unknown keys inside the batch are ignored")
        void ignoresUnknownKeys() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");

            cache.evictMany(List.of("a", "ghost"));

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("an empty batch evicts nothing")
        void emptyBatchIsNoOp() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");

            cache.evictMany(List.of());

            assertEquals("1", cache.getIfPresent("a"));
        }

        @Test
        @DisplayName("any Iterable implementation is accepted")
        void acceptsAnyIterable() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");
            Iterable<String> onceOnly = new Iterable<String>() {
                @Override
                public Iterator<String> iterator() {
                    return List.of("a").iterator();
                }
            };

            cache.evictMany(onceOnly);

            assertEquals(Map.of("b", "2"), cache.getAll());
        }

        @Test
        @DisplayName("evicting every key empties the cache")
        void canEmptyTheCache() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");

            cache.evictMany(List.of("a", "b"));

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("a null batch is rejected with NPE")
        void rejectsNullKeys() {
            assertThrows(NullPointerException.class, () -> cache().evictMany(null));
        }

        @Test
        @DisplayName("a batch containing a null key is rejected with NPE")
        void rejectsNullKeyInBatch() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            List<String> keys = new java.util.ArrayList<>();
            keys.add(null);

            assertThrows(NullPointerException.class, () -> cache.evictMany(keys));
        }
    }

    @Nested
    @DisplayName("#clear()")
    class Clear {

        @Test
        void removesAllMappings() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.put("b", "2");

            cache.clear();

            assertTrue(cache.getAll().isEmpty());
            assertNull(cache.getIfPresent("a"));
        }

        @Test
        @DisplayName("clearing an empty cache is a no-op")
        void emptyCacheIsNoOp() {
            CaffeineCache<String, String> cache = cache();
            cache.clear();

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("clearing twice is a no-op the second time")
        void isIdempotent() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");

            cache.clear();
            cache.clear();

            assertTrue(cache.getAll().isEmpty());
        }

        @Test
        @DisplayName("the cache stays usable after clear")
        void remainsUsable() {
            CaffeineCache<String, String> cache = cache();
            cache.put("a", "1");
            cache.clear();

            cache.put("b", "2");
            assertEquals("2", cache.getIfPresent("b"));
            assertEquals("loaded", cache.get("c", key -> "loaded"));
        }

        @Test
        @DisplayName("clear does not change the cache name")
        void keepsTheName() {
            CaffeineCache<String, String> cache = cache();
            cache.clear();

            assertEquals("test-cache", cache.getName());
        }
    }

    @Nested
    @DisplayName("cache spec handling")
    class CacheSpec {

        @Test
        @DisplayName("the default spec retains values written during the test")
        void defaultSpecRetainsValues() {
            CaffeineCache<String, String> cache = cache(DEFAULT_SPEC);
            cache.put("alpha", "one");

            assertEquals("one", cache.getIfPresent("alpha"));
        }

        @Test
        @DisplayName("expireAfterWrite=0s makes every entry unreadable right away")
        void zeroExpiryNeverRetainsAnything() {
            CaffeineCache<String, String> cache = cache(ALREADY_EXPIRED_SPEC);

            for (int attempt = 0; attempt < 500; attempt++) {
                cache.put("key" + attempt, "value");
                assertNull(cache.getIfPresent("key" + attempt), "entry " + attempt + " was still readable");
            }
        }

        @ParameterizedTest(name = "[{index}] spec \"{0}\" is rejected at construction")
        @ValueSource(strings = {
                "maximumSize=-1",
                "foo=bar",
                "expireAfterWrite=abc",
                "expireAfterWrite=0"
        })
        @DisplayName("an invalid spec fails fast while the cache is created")
        void rejectsInvalidSpec(String spec) {
            assertThrows(IllegalArgumentException.class, () -> new CaffeineCache<>("broken", spec));
        }

        @Test
        @DisplayName("a null spec is rejected with NPE")
        void rejectsNullSpec() {
            assertThrows(NullPointerException.class, () -> new CaffeineCache<>("broken", null));
        }

        @Test
        @DisplayName("an empty spec builds an unrestricted cache that still stores values")
        void emptySpecBuildsUnboundedCache() {
            CaffeineCache<String, String> cache = cache("");
            cache.put("alpha", "one");

            assertEquals("one", cache.getIfPresent("alpha"));
        }

        @Test
        @DisplayName("the spec is applied per instance: two caches do not share state")
        void instancesAreIsolated() {
            CaffeineCache<String, String> first = cache();
            CaffeineCache<String, String> second = cache();

            first.put("alpha", "one");

            assertNull(second.getIfPresent("alpha"));
        }

        @Test
        @DisplayName("the default spec really configures Caffeine with 16 entries and a one hour expiry")
        void defaultSpecIsWhatCaffeineUnderstands() {
            com.github.benmanes.caffeine.cache.Cache<String, String> caffeine = Caffeine.from(DEFAULT_SPEC).build();

            assertEquals(16L, caffeine.policy().eviction().orElseThrow().getMaximum());
            assertEquals(java.time.Duration.ofHours(1),
                    caffeine.policy().expireAfterWrite().orElseThrow().getExpiresAfter());
            assertFalse(caffeine.policy().isRecordingStats());
        }

        @Test
        @DisplayName("a spec with a one second expiry keeps entries that were written a moment ago")
        void shortExpiryStillRetainsFreshEntries() {
            CaffeineCache<String, String> cache = cache("maximumSize=16,expireAfterWrite=1s");
            cache.put("alpha", "one");

            assertNotNull(cache.getIfPresent("alpha"));
        }
    }

    @Nested
    @DisplayName("general behaviour")
    class General {

        @Test
        @DisplayName("the implementation is final and exposes the Cache interface")
        void typeShape() {
            assertTrue(java.lang.reflect.Modifier.isFinal(CaffeineCache.class.getModifiers()));
            assertTrue(Cache.class.isAssignableFrom(CaffeineCache.class));
        }

        @Test
        @DisplayName("the constructor is package private, caches are only created by the service")
        void constructorIsPackagePrivate() {
            var constructors = CaffeineCache.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertFalse(java.lang.reflect.Modifier.isPublic(constructors[0].getModifiers()));
        }

        @Test
        @DisplayName("a size bounded cache still serves the entry it was given last")
        void sizeBoundedCacheServesTheLatestEntry() {
            CaffeineCache<String, String> cache = cache("maximumSize=1");
            cache.put("only", "value");

            assertEquals("value", cache.getIfPresent("only"));
        }

        @Test
        @DisplayName("values may be any object, not only strings")
        void supportsAnyValueType() {
            CaffeineCache<String, Map<String, Object>> cache = new CaffeineCache<>("objects", DEFAULT_SPEC);
            Map<String, Object> payload = new HashMap<>();
            payload.put("k", "v");

            cache.put("payload", payload);

            assertSame(payload, cache.getIfPresent("payload"));
        }
    }
}
