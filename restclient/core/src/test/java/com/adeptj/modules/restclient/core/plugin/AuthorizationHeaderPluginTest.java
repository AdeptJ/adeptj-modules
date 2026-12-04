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

package com.adeptj.modules.restclient.core.plugin;

import com.adeptj.modules.restclient.core.plugin.AuthorizationHeaderPlugin.AuthType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.annotation.versioning.ConsumerType;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AuthorizationHeaderPlugin} and its {@link AuthType} scheme enum.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AuthorizationHeaderPlugin")
class AuthorizationHeaderPluginTest {

    @Nested
    @DisplayName("AuthType")
    class AuthTypeEnum {

        @Test
        @DisplayName("exactly the Basic and Bearer schemes are modelled")
        void declaresBasicAndBearer() {
            assertEquals(List.of("BASIC", "BEARER"),
                    Arrays.stream(AuthType.values()).map(Enum::name).toList());
        }

        @ParameterizedTest(name = "{0}.getValue() = {1}")
        @CsvSource({"BASIC,Basic", "BEARER,Bearer"})
        @DisplayName("the wire value is the RFC 7235 scheme, capitalised")
        void wireValue(String name, String expectedValue) {
            assertEquals(expectedValue, AuthType.valueOf(name).getValue());
        }

        @ParameterizedTest
        @EnumSource(AuthType.class)
        @DisplayName("toString is the wire value, so string concatenation builds the header directly")
        void toStringIsTheWireValue(AuthType type) {
            assertEquals(type.getValue(), type.toString());
        }

        @ParameterizedTest
        @EnumSource(AuthType.class)
        @DisplayName("valueOf round trips")
        void roundTrips(AuthType type) {
            assertSame(type, AuthType.valueOf(type.name()));
        }

        @ParameterizedTest
        @ValueSource(strings = {"basic", "bearer", "Basic", "Bearer", "DIGEST", "", "TOKEN"})
        @DisplayName("names are case sensitive and no other scheme exists")
        void unknownNamesAreRejected(String name) {
            assertThrows(IllegalArgumentException.class, () -> AuthType.valueOf(name), name);
        }

        @Test
        @DisplayName("the header value shape is '<scheme> <credentials>'")
        void headerValueShape() {
            assertEquals("Bearer abc.def", AuthType.BEARER.getValue() + " " + "abc.def");
            assertEquals("Basic dXNlcjpwYXNz", AuthType.BASIC.getValue() + " " + "dXNlcjpwYXNz");
        }

        @Test
        @DisplayName("the ordinals are stable")
        void ordinals() {
            assertEquals(0, AuthType.BASIC.ordinal());
            assertEquals(1, AuthType.BEARER.ordinal());
        }
    }

    @Nested
    @DisplayName("plugin implementations")
    class PluginImplementation {

        @Test
        @DisplayName("a mocked plugin exposes exactly the three contract methods")
        void contractMethods() {
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            when(plugin.getType()).thenReturn(AuthType.BEARER);
            when(plugin.getValue()).thenReturn("token-value");
            when(plugin.getPathPatterns()).thenReturn(List.of("/api/**"));

            assertEquals(AuthType.BEARER, plugin.getType());
            assertEquals("token-value", plugin.getValue());
            assertEquals(List.of("/api/**"), plugin.getPathPatterns());
            verify(plugin).getPathPatterns();
        }

        @ParameterizedTest(name = "{0} patterns")
        @CsvSource({"1", "2", "5"})
        @DisplayName("any number of Ant patterns may be declared")
        void anyNumberOfPatterns(int count) {
            List<String> patterns = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                patterns.add("/api/v" + i + "/**");
            }
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            when(plugin.getPathPatterns()).thenReturn(patterns);
            assertEquals(count, plugin.getPathPatterns().size());
        }

        @Test
        @DisplayName("a hand written implementation is equally valid")
        void handWrittenImplementation() {
            AuthorizationHeaderPlugin plugin = new AuthorizationHeaderPlugin() {
                @Override
                public AuthType getType() {
                    return AuthType.BASIC;
                }

                @Override
                public String getValue() {
                    return "dXNlcjpwYXNz";
                }

                @Override
                public List<String> getPathPatterns() {
                    return List.of("/api/users/*", "/api/admin/**");
                }
            };
            assertEquals(AuthType.BASIC, plugin.getType());
            assertEquals("dXNlcjpwYXNz", plugin.getValue());
            assertEquals(2, plugin.getPathPatterns().size());
        }

        @Test
        @DisplayName("an implementation with no patterns is a valid no-op plugin")
        void emptyPatternList() {
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            when(plugin.getPathPatterns()).thenReturn(List.of());
            assertTrue(plugin.getPathPatterns().isEmpty());
        }

        @Test
        @DisplayName("a plugin returning null values is not defended against by the contract")
        void nullValuesAreNotRejected() {
            AuthorizationHeaderPlugin plugin = mock(AuthorizationHeaderPlugin.class);
            when(plugin.getValue()).thenReturn(null);
            // getType is not stubbed: the contract does not enforce the @NotNull annotations at runtime
            assertNull(plugin.getValue());
            assertNull(plugin.getType());
        }

        @Test
        @DisplayName("the @ConsumerType marker is class retained, so it is invisible to reflection")
        void isConsumerType() {
            assertTrue(AuthorizationHeaderPlugin.class.isInterface());
            assertEquals(RetentionPolicy.CLASS,
                    ConsumerType.class.getAnnotation(Retention.class).value());
            assertNull(AuthorizationHeaderPlugin.class.getAnnotation(ConsumerType.class));
        }
    }
}
