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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CaffeineCacheConfigFactoryBindException}, thrown when two factory configurations
 * claim the same cache name.
 */
@DisplayName("CaffeineCacheConfigFactoryBindException")
class CaffeineCacheConfigFactoryBindExceptionTest {

    private static final String DEFAULT_SPEC = "maximumSize=16,expireAfterWrite=3600s";

    /**
     * {@link Modifier} has no package private predicate.
     */
    private static boolean isPackagePrivate(int modifiers) {
        return !Modifier.isPublic(modifiers) && !Modifier.isProtected(modifiers)
                && !Modifier.isPrivate(modifiers);
    }

    private static CaffeineCacheConfigFactoryBindException exception() {
        return new CaffeineCacheConfigFactoryBindException("Cache(app-cache) already exists");
    }

    private static Map<String, Object> configuration(String pid, String cacheName) {
        Map<String, Object> properties = new HashMap<>();
        properties.put(org.osgi.framework.Constants.SERVICE_PID,
                "com.adeptj.modules.cache.caffeine.CaffeineCacheConfig.factory~" + pid);
        properties.put("cache.name", cacheName);
        properties.put("cache.spec", DEFAULT_SPEC);
        return properties;
    }

    private static byte[] serialize(CaffeineCacheConfigFactoryBindException exception) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(exception);
        }
        return bytes.toByteArray();
    }

    private static CaffeineCacheConfigFactoryBindException deserialize(byte[] serialized) throws Exception {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(serialized))) {
            return assertInstanceOf(CaffeineCacheConfigFactoryBindException.class, in.readObject());
        }
    }

    @Nested
    @DisplayName("message handling")
    class Message {

        @Test
        void keepsTheMessage() {
            assertEquals("Cache(app-cache) already exists", exception().getMessage());
        }

        @Test
        @DisplayName("a null message is allowed, Throwable does not validate it")
        void allowsNullMessage() {
            assertNull(new CaffeineCacheConfigFactoryBindException(null).getMessage());
        }

        @Test
        void allowsAnEmptyMessage() {
            assertEquals("", new CaffeineCacheConfigFactoryBindException("").getMessage());
        }

        @Test
        @DisplayName("there is never a cause behind this exception")
        void hasNoCause() {
            assertNull(exception().getCause());
        }

        @Test
        @DisplayName("no suppressed exceptions are attached")
        void hasNoSuppressed() {
            assertArrayEquals(new Throwable[0], exception().getSuppressed());
        }

        @Test
        @DisplayName("toString is the class name plus the message, which is what the WebConsole shows")
        void toStringUsesTheClassName() {
            assertTrue(exception().toString().endsWith(": Cache(app-cache) already exists"),
                    exception().toString());
        }
    }

    @Nested
    @DisplayName("type shape")
    class TypeShape {

        @Test
        @DisplayName("is unchecked, so DS logs it and leaves the reference unsatisfied")
        void isUnchecked() {
            assertInstanceOf(RuntimeException.class, exception());
        }

        @Test
        @DisplayName("the exception type is package private, it never escapes the bundle's internal package")
        void typeIsPackagePrivate() {
            assertTrue(isPackagePrivate(CaffeineCacheConfigFactoryBindException.class.getModifiers()));
        }

        @Test
        @DisplayName("declares exactly one constructor taking a message")
        void declaresOneConstructor() {
            Constructor<?>[] constructors = CaffeineCacheConfigFactoryBindException.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertEquals(1, constructors[0].getParameterCount());
            assertEquals(String.class, constructors[0].getParameterTypes()[0]);
            assertTrue(isPackagePrivate(constructors[0].getModifiers()));
        }

        @Test
        @DisplayName("adds no instance state of its own on top of Throwable")
        void addsNoFields() {
            // only the declared serialVersionUID, no per instance state
            assertEquals(1, CaffeineCacheConfigFactoryBindException.class.getDeclaredFields().length);
            var field = CaffeineCacheConfigFactoryBindException.class.getDeclaredFields()[0];
            assertEquals("serialVersionUID", field.getName());
            assertTrue(Modifier.isStatic(field.getModifiers()));
            assertTrue(Modifier.isPrivate(field.getModifiers()));
        }

        @Test
        @DisplayName("keeps the declared serial version uid when serialized")
        void keepsSerialVersionUid() {
            ObjectStreamClass descriptor = ObjectStreamClass.lookup(CaffeineCacheConfigFactoryBindException.class);
            assertEquals(1539582056947196713L, descriptor.getSerialVersionUID());
        }

        @Test
        @DisplayName("survives a serialization round trip with its message intact")
        void isSerializable() throws Exception {
            CaffeineCacheConfigFactoryBindException original = exception();

            CaffeineCacheConfigFactoryBindException copy = deserialize(serialize(original));

            assertEquals(original.getMessage(), copy.getMessage());
            assertNull(copy.getCause());
        }
    }

    @Nested
    @DisplayName("thrown by the service")
    class ThrownByService {

        @Test
        @DisplayName("is raised from the bind method when the cache name is already taken")
        void raisedFromBind() {
            CaffeineCacheService service = new CaffeineCacheService();
            service.bindCaffeineCacheConfigFactory(configuration("pid-1", "app-cache"));

            CaffeineCacheConfigFactoryBindException thrown = assertThrows(
                    CaffeineCacheConfigFactoryBindException.class,
                    () -> service.bindCaffeineCacheConfigFactory(configuration("pid-2", "app-cache")));

            assertEquals(CaffeineCacheService.class.getName(), thrown.getStackTrace()[0].getClassName());
            assertEquals("bindCaffeineCacheConfigFactory", thrown.getStackTrace()[0].getMethodName());
        }

        @Test
        @DisplayName("the losing configuration registers nothing and the winning cache stays usable")
        void loserOfTheRaceIsNotRegistered() {
            CaffeineCacheService service = new CaffeineCacheService();
            service.bindCaffeineCacheConfigFactory(configuration("pid-1", "app-cache"));
            Cache<String, String> winner = service.getCache("app-cache");
            winner.put("key", "value");

            assertThrows(CaffeineCacheConfigFactoryBindException.class,
                    () -> service.bindCaffeineCacheConfigFactory(configuration("pid-2", "app-cache")));

            assertEquals("value", winner.getIfPresent("key"));
            assertSame(winner, service.getCache("app-cache"));

            // a configuration with a fresh name can still be bound afterwards
            service.bindCaffeineCacheConfigFactory(configuration("pid-3", "free-name"));
            assertNotNull(service.getCache("free-name"));
        }
    }
}
