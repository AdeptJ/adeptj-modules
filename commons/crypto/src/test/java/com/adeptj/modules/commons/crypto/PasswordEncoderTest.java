/*
###############################################################################
#                                                                             #
#    Copyright 2016-2024, AdeptJ (http://www.adeptj.com)                      #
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

package com.adeptj.modules.commons.crypto;

import com.adeptj.modules.commons.crypto.internal.BCryptPasswordEncoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for the {@link PasswordEncoder} provider API.
 *
 * <p>The package is semantically versioned, so the declared surface is asserted explicitly:
 * adding, removing or changing a method here breaks every consumer bundle.</p>
 *
 * @author Rakesh Kumar
 */
class PasswordEncoderTest {

    private static final String PROVIDER_TYPE = "Lorg/osgi/annotation/versioning/ProviderType;";

    private static PasswordEncoder encoder() {
        Map<String, String> properties = new HashMap<>();
        properties.put("bcrypt.exponential.cost", "4");
        BundleContext context = mock(BundleContext.class);
        when(context.getProperty(anyString()))
                .thenAnswer(invocation -> properties.get(invocation.<String>getArgument(0)));
        return new BCryptPasswordEncoder(context);
    }

    /**
     * {@code @ProviderType} is kept in the class file only, so reflection cannot see it.
     */
    private static String classFileConstants(Class<?> type) throws Exception {
        String resource = type.getName().replace('.', '/') + ".class";
        try (InputStream in = PasswordEncoderTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertTrue(in != null, "no class file resource for " + type.getName());
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    /**
     * Every API method is public and abstract, and never forces a consumer to catch anything.
     */
    private static void assertDeclaredOperation(String name, Class<?> returnType, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        Method method = PasswordEncoder.class.getMethod(name, parameterTypes);
        assertEquals(returnType, method.getReturnType(), name);
        assertArrayEquals(parameterTypes, method.getParameterTypes(), name);
        assertTrue(Modifier.isAbstract(method.getModifiers()), name);
        assertEquals(0, method.getExceptionTypes().length,
                name + " must not force consumers to catch checked exceptions");
    }

    @Test
    @DisplayName("is a public interface, so consumers never depend on the BCrypt implementation")
    void isAPublicInterface() {
        assertTrue(PasswordEncoder.class.isInterface());
        assertTrue(Modifier.isPublic(PasswordEncoder.class.getModifiers()));
    }

    @Test
    @DisplayName("is marked @ProviderType, which makes the package a versioned API")
    void isMarkedProviderType() throws Exception {
        assertTrue(classFileConstants(PasswordEncoder.class).contains(PROVIDER_TYPE));
    }

    @Test
    @DisplayName("declares the four operations, abstract and free of checked exceptions")
    void declaresTheFourOperations() throws Exception {
        assertDeclaredOperation("encode", String.class, String.class);
        assertDeclaredOperation("encode", String.class, byte[].class);
        assertDeclaredOperation("matches", boolean.class, String.class, String.class);
        assertDeclaredOperation("matches", boolean.class, byte[].class, String.class);
    }

    @Test
    @DisplayName("declares nothing else")
    void declaresNothingElse() {
        assertEquals("encode, matches", Arrays.stream(PasswordEncoder.class.getDeclaredMethods())
                .map(Method::getName).sorted().distinct().collect(Collectors.joining(", ")));
        assertEquals(4, PasswordEncoder.class.getDeclaredMethods().length);
        assertEquals(0, PasswordEncoder.class.getDeclaredFields().length);
        assertEquals(0, PasswordEncoder.class.getDeclaredConstructors().length);
    }

    @Test
    @DisplayName("the BCrypt implementation satisfies the contract through the interface")
    void implementationSatisfiesTheContract() {
        PasswordEncoder passwordEncoder = encoder();
        assertInstanceOf(BCryptPasswordEncoder.class, passwordEncoder);
        assertTrue(passwordEncoder.matches("pass123", passwordEncoder.encode("pass123")));
        assertTrue(passwordEncoder.matches("pass123".getBytes(StandardCharsets.UTF_8),
                passwordEncoder.encode("pass123".getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    @DisplayName("the interface offers no way to read a password back from the hash")
    void encodingIsOneWay() {
        PasswordEncoder passwordEncoder = encoder();
        String encoded = passwordEncoder.encode("pass123");
        assertFalse(encoded.contains("pass123"));
        assertFalse(passwordEncoder.matches("pass124", encoded));
    }

    @Test
    @DisplayName("invalid password material reaches the caller as this package's IllegalArgumentException")
    void invalidInputUsesThePackageContract() {
        PasswordEncoder passwordEncoder = encoder();
        assertThrows(IllegalArgumentException.class, () -> passwordEncoder.encode(""));
    }
}
