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

import com.adeptj.modules.commons.crypto.internal.AesGcmCryptoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for the {@link CryptoService} provider API.
 *
 * <p>The package is semantically versioned, so the declared surface is asserted explicitly:
 * adding, removing or changing a method here breaks every consumer bundle.</p>
 *
 * @author Rakesh Kumar
 */
class CryptoServiceTest {

    private static final String PROVIDER_TYPE = "Lorg/osgi/annotation/versioning/ProviderType;";

    private static BundleContext framework() {
        Map<String, String> properties = new HashMap<>();
        properties.put("crypto.key", "adeptj-secret");
        properties.put("crypto.salt", "0123456789abcdef");
        properties.put("crypto.iterations", "1000");
        BundleContext context = mock(BundleContext.class);
        when(context.getProperty(anyString()))
                .thenAnswer(invocation -> properties.get(invocation.<String>getArgument(0)));
        return context;
    }

    private static CryptoService service() {
        return new AesGcmCryptoService(framework());
    }

    /**
     * {@code @ProviderType} is kept in the class file only, so reflection cannot see it.
     */
    private static String classFileConstants(Class<?> type) throws Exception {
        String resource = type.getName().replace('.', '/') + ".class";
        try (InputStream in = CryptoServiceTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertTrue(in != null, "no class file resource for " + type.getName());
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    @Test
    @DisplayName("is a public interface, so consumers never depend on the AES implementation")
    void isAPublicInterface() {
        assertTrue(CryptoService.class.isInterface());
        assertTrue(Modifier.isPublic(CryptoService.class.getModifiers()));
    }

    @Test
    @DisplayName("is marked @ProviderType, which makes the package a versioned API")
    void isMarkedProviderType() throws Exception {
        assertTrue(classFileConstants(CryptoService.class).contains(PROVIDER_TYPE));
    }

    @ParameterizedTest(name = "{0}(String) : String")
    @CsvSource({"encrypt", "decrypt"})
    @DisplayName("declares the two String transforms, abstract and without checked exceptions")
    void declaresTheTwoTransforms(String name) throws Exception {
        Method method = CryptoService.class.getMethod(name, String.class);
        assertEquals(String.class, method.getReturnType());
        assertArrayEquals(new Class<?>[]{String.class}, method.getParameterTypes());
        assertTrue(Modifier.isAbstract(method.getModifiers()));
        assertEquals(0, method.getExceptionTypes().length,
                "the API must not force consumers to catch checked exceptions");
    }

    @Test
    @DisplayName("declares nothing else")
    void declaresNothingElse() {
        assertEquals("decrypt, encrypt", Arrays.stream(CryptoService.class.getDeclaredMethods())
                .map(Method::getName).sorted().collect(Collectors.joining(", ")));
        assertEquals(0, CryptoService.class.getDeclaredFields().length);
        assertEquals(0, CryptoService.class.getDeclaredConstructors().length);
    }

    @Test
    @DisplayName("the AES implementation satisfies the contract through the interface")
    void implementationSatisfiesTheContract() {
        CryptoService cryptoService = service();
        assertInstanceOf(AesGcmCryptoService.class, cryptoService);
        assertEquals("round trip", cryptoService.decrypt(cryptoService.encrypt("round trip")));
    }

    @Test
    @DisplayName("failures reach the caller as the module's own unchecked CryptoException")
    void failuresUseTheModuleException() {
        CryptoService cryptoService = service();
        CryptoException thrown = assertThrows(CryptoException.class, () -> cryptoService.encrypt(""));
        assertInstanceOf(IllegalArgumentException.class, thrown.getCause());
    }
}
