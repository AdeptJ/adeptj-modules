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

package com.adeptj.modules.commons.cache;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Tests for {@link CacheUtil}.
 *
 * <p>{@code CacheUtil} reads the flat configuration map that Felix ConfigAdmin hands to a
 * configuration factory component, so the tests feed real {@code HashMap}s using the real
 * configuration keys ({@code cache.name}, {@code cache.spec}, {@code service.pid}).</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CacheUtil")
class CacheUtilTest {

    private static final String KEY_CACHE_NAME = "cache.name";

    private static final String KEY_CACHE_SPEC = "cache.spec";

    private static final String KEY_SERVICE_PID = "service.pid";

    @Mock
    private Cache<String, String> cache;

    private static Map<String, Object> config(String key, Object value) {
        Map<String, Object> properties = new HashMap<>();
        if (key != null) {
            properties.put(key, value);
        }
        return properties;
    }

    @Nested
    @DisplayName("#getCacheName(Map)")
    class GetCacheName {

        @Test
        void returnsTheConfiguredName() {
            assertEquals("app-cache", CacheUtil.getCacheName(config(KEY_CACHE_NAME, "app-cache")));
        }

        @ParameterizedTest(name = "[{index}] trimmed to \"{1}\"")
        @CsvSource({
                "'  app-cache  ', app-cache",
                "'\tapp-cache\t', app-cache",
                "' my app cache ',my app cache"
        })
        void trimsTheConfiguredName(String configured, String expected) {
            assertEquals(expected, CacheUtil.getCacheName(config(KEY_CACHE_NAME, configured)));
        }

        @ParameterizedTest(name = "[{index}] blank value \"{0}\" is rejected")
        @ValueSource(strings = {"", "   ", "\t\n"})
        void rejectsBlankName(String configured) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> CacheUtil.getCacheName(config(KEY_CACHE_NAME, configured)));
            assertEquals("cache.name property can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a configuration without the cache.name key is rejected")
        void rejectsMissingName() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> CacheUtil.getCacheName(new HashMap<>()));
            assertEquals("cache.name property can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("an explicit null value is rejected instead of returning null")
        void rejectsNullValue() {
            assertThrows(IllegalArgumentException.class, () -> CacheUtil.getCacheName(config(KEY_CACHE_NAME, null)));
        }

        @Test
        @DisplayName("the value is cast to String, a non String value throws ClassCastException")
        void castsTheValueToString() {
            assertThrows(ClassCastException.class, () -> CacheUtil.getCacheName(config(KEY_CACHE_NAME, 42)));
        }

        @Test
        void requiresANonNullMap() {
            assertThrows(NullPointerException.class, () -> CacheUtil.getCacheName(null));
        }
    }

    @Nested
    @DisplayName("#getCacheSpec(Map)")
    class GetCacheSpec {

        @Test
        void returnsTheConfiguredSpec() {
            assertEquals("maximumSize=16,expireAfterWrite=3600s",
                    CacheUtil.getCacheSpec(config(KEY_CACHE_SPEC, "maximumSize=16,expireAfterWrite=3600s")));
        }

        @Test
        void trimsTheConfiguredSpec() {
            assertEquals("maximumSize=100", CacheUtil.getCacheSpec(config(KEY_CACHE_SPEC, " maximumSize=100 ")));
        }

        @Test
        void rejectsBlankSpec() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> CacheUtil.getCacheSpec(config(KEY_CACHE_SPEC, "  ")));
            assertEquals("cache.spec property can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a configuration that only has a name is rejected")
        void rejectsMissingSpec() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> CacheUtil.getCacheSpec(Map.of(KEY_CACHE_NAME, "app-cache")));
            assertEquals("cache.spec property can't be null!!", thrown.getMessage());
        }

        @Test
        void castsTheValueToString() {
            assertThrows(ClassCastException.class, () -> CacheUtil.getCacheSpec(config(KEY_CACHE_SPEC, 16L)));
        }

        @Test
        void requiresANonNullMap() {
            assertThrows(NullPointerException.class, () -> CacheUtil.getCacheSpec(null));
        }
    }

    @Nested
    @DisplayName("#getServicePid(Map)")
    class GetServicePid {

        @Test
        void returnsThePidProvidedByConfigAdmin() {
            Map<String, Object> properties = new HashMap<>();
            properties.put(KEY_SERVICE_PID, "com.adeptj.modules.cache.caffeine.CaffeineCacheConfig.factory~app");
            properties.put(KEY_CACHE_NAME, "app-cache");
            assertEquals("com.adeptj.modules.cache.caffeine.CaffeineCacheConfig.factory~app",
                    CacheUtil.getServicePid(properties));
        }

        @Test
        @DisplayName("a configuration without a pid yields null, the value is not validated")
        void missingPidIsNull() {
            assertNull(CacheUtil.getServicePid(config(KEY_CACHE_NAME, "app-cache")));
        }

        @Test
        @DisplayName("unlike name and spec, a blank pid is accepted")
        void blankPidIsAccepted() {
            assertEquals("   ", CacheUtil.getServicePid(config(KEY_SERVICE_PID, "   ")));
        }

        @Test
        @DisplayName("the pid is returned untrimmed, unlike name and spec")
        void pidIsNotTrimmed() {
            assertEquals("  pid  ", CacheUtil.getServicePid(config(KEY_SERVICE_PID, "  pid  ")));
        }

        @Test
        void castsTheValueToString() {
            assertThrows(ClassCastException.class, () -> CacheUtil.getServicePid(config(KEY_SERVICE_PID, 7)));
        }

        @Test
        void requiresANonNullMap() {
            assertThrows(NullPointerException.class, () -> CacheUtil.getServicePid(null));
        }

        @Test
        @DisplayName("the key read is the OSGi service.pid constant")
        void usesTheOsgiServicePidConstant() {
            assertEquals(org.osgi.framework.Constants.SERVICE_PID, KEY_SERVICE_PID);
        }
    }

    @Nested
    @DisplayName("#nullSafeClear(Cache)")
    class NullSafeClear {

        @Test
        void clearsAGivenCache() {
            CacheUtil.nullSafeClear(cache);
            verify(cache).clear();
            verifyNoMoreInteractions(cache);
        }

        @Test
        @DisplayName("a null cache is skipped instead of throwing NPE")
        void toleratesNullCache() {
            CacheUtil.nullSafeClear(null);
        }

        @Test
        @DisplayName("calling it twice clears twice, it is not idempotent by design")
        void clearsOnEveryCall() {
            CacheUtil.nullSafeClear(cache);
            CacheUtil.nullSafeClear(cache);
            verify(cache, times(2)).clear();
        }

        @Test
        @DisplayName("an exception raised by the cache propagates to the caller")
        void propagatesClearFailure() {
            @SuppressWarnings("unchecked")
            Cache<String, String> failing = mock(Cache.class);
            doThrow(new IllegalStateException("cache backend is down")).when(failing).clear();

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> CacheUtil.nullSafeClear(failing));
            assertEquals("cache backend is down", thrown.getMessage());
        }

        @Test
        @DisplayName("only the cache handed in is touched")
        void clearsExactlyTheGivenInstance() {
            @SuppressWarnings("unchecked")
            Cache<String, String> untouched = mock(Cache.class);
            CacheUtil.nullSafeClear(cache);
            verifyNoInteractions(untouched);
            verify(cache).clear();
        }
    }

    @Nested
    @DisplayName("class shape")
    class ClassShape {

        @Test
        @DisplayName("the utility class is final so it can not be extended")
        void isFinal() {
            assertTrue(Modifier.isFinal(CacheUtil.class.getModifiers()));
        }

        @Test
        @DisplayName("it exposes exactly one private no-arg constructor")
        void hasASinglePrivateConstructor() {
            Constructor<?>[] constructors = CacheUtil.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertTrue(Modifier.isPrivate(constructors[0].getModifiers()));
            assertEquals(0, constructors[0].getParameterCount());
        }

        @Test
        @DisplayName("the private constructor does no work and can not fail")
        void privateConstructorSucceeds() throws Exception {
            Constructor<?> constructor = CacheUtil.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            assertDoesNotThrow(() -> {
                try {
                    assertInstanceOf(CacheUtil.class, constructor.newInstance());
                } catch (InvocationTargetException ex) {
                    throw new AssertionError("private constructor must not throw", ex);
                }
            });
        }

        @Test
        @DisplayName("all declared methods are public and static")
        void onlyStaticMethods() {
            java.util.Arrays.stream(CacheUtil.class.getDeclaredMethods()).forEach(method -> {
                assertTrue(Modifier.isPublic(method.getModifiers()), method.getName() + " must be public");
                assertTrue(Modifier.isStatic(method.getModifiers()), method.getName() + " must be static");
            });
        }
    }
}
