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

package com.adeptj.modules.restclient.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ClientResponseUtil}.
 */
@DisplayName("ClientResponseUtil")
class ClientResponseUtilTest {

    @Nested
    @DisplayName("#isSkipResponseDeserialization(Class)")
    class IsSkipResponseDeserialization {

        @ParameterizedTest(name = "skip deserialization for {0} -> {1}")
        @MethodSource("responseTypes")
        void decidesFromTheRequestedType(Class<?> responseAs, boolean expected) {
            assertEquals(expected, ClientResponseUtil.isSkipResponseDeserialization(responseAs));
        }

        static Stream<Arguments> responseTypes() {
            return Stream.of(
                    // no type at all means nothing to deserialize into
                    Arguments.of(void.class, true),
                    Arguments.of(Void.class, true),
                    Arguments.of(Object.class, true),
                    // everything else is a real deserialization target
                    Arguments.of(String.class, false),
                    Arguments.of(Integer.class, false),
                    Arguments.of(int.class, false),
                    Arguments.of(Long.class, false),
                    Arguments.of(boolean.class, false),
                    Arguments.of(Map.class, false),
                    Arguments.of(List.class, false),
                    Arguments.of(byte[].class, false),
                    Arguments.of(Object[].class, false),
                    Arguments.of(JavaBean.class, false));
        }

        @Test
        @DisplayName("null is skipped, it is the documented 'no deserialization' signal")
        void nullIsSkipped() {
            assertTrue(ClientResponseUtil.isSkipResponseDeserialization(null));
        }

        @Test
        @DisplayName("void.class and Void.class are distinct but both skipped")
        void voidAndVoidDifferButAreBothSkipped() {
            assertFalse(void.class == Void.class, "the two Class objects must be different");
            assertTrue(ClientResponseUtil.isSkipResponseDeserialization(void.class));
            assertTrue(ClientResponseUtil.isSkipResponseDeserialization(Void.class));
        }

        @ParameterizedTest
        @ValueSource(classes = {Object.class, void.class, Void.class})
        @DisplayName("the comparison is by Class identity, not by name or assignability")
        void identityBasedComparison(Class<?> responseAs) {
            assertTrue(ClientResponseUtil.isSkipResponseDeserialization(responseAs));
            // a subclass of Object is not Object, so it is not skipped
            assertFalse(ClientResponseUtil.isSkipResponseDeserialization(SubclassOfObject.class));
        }

        @Test
        @DisplayName("an anonymous Object subclass is not skipped")
        void anonymousSubclassIsNotSkipped() {
            assertFalse(ClientResponseUtil.isSkipResponseDeserialization(new Object() {
            }.getClass()));
        }
    }

    @Test
    @DisplayName("the utility is a non instantiable holder")
    void privateConstructor() throws Exception {
        Constructor<?>[] constructors = ClientResponseUtil.class.getDeclaredConstructors();
        assertEquals(1, constructors.length);
        assertTrue(Modifier.isPrivate(constructors[0].getModifiers()));
        constructors[0].setAccessible(true);
        assertDoesNotThrow(() -> constructors[0].newInstance());
    }

    static class JavaBean {
    }

    static class SubclassOfObject extends Object {
    }
}
