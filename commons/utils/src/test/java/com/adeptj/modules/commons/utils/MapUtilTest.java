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

package com.adeptj.modules.commons.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link MapUtil}.
 */
@DisplayName("MapUtil")
class MapUtilTest {

    @Nested
    @DisplayName("#size(Map)")
    class Size {

        @ParameterizedTest(name = "size of {0} map is 0")
        @NullSource
        @EmptySource
        void nullOrEmptyMapIsZero(Map<Object, Object> map) {
            assertEquals(0, MapUtil.size(map));
        }

        @ParameterizedTest(name = "size of map with {0} entries is {0}")
        @ValueSource(ints = {1, 2, 50})
        void nonEmptyMapReturnsRealSize(int entries) {
            Map<String, String> map = new java.util.HashMap<>();
            for (int i = 0; i < entries; i++) {
                map.put("key" + i, "value" + i);
            }
            assertEquals(entries, MapUtil.size(map));
        }
    }

    @Nested
    @DisplayName("#isEmpty(Map)")
    class IsEmpty {

        @ParameterizedTest
        @NullSource
        @EmptySource
        void nullOrEmptyMapIsEmpty(Map<Object, Object> map) {
            assertTrue(MapUtil.isEmpty(map));
        }

        @Test
        void nonEmptyMapIsNotEmpty() {
            assertFalse(MapUtil.isEmpty(Map.of("k", "v")));
        }
    }

    @Nested
    @DisplayName("#isNotEmpty(Map)")
    class IsNotEmpty {

        @ParameterizedTest
        @NullSource
        @EmptySource
        void nullOrEmptyMapIsNotNonEmpty(Map<Object, Object> map) {
            assertFalse(MapUtil.isNotEmpty(map));
        }

        @Test
        void nonEmptyMapIsNonEmpty() {
            assertTrue(MapUtil.isNotEmpty(Collections.singletonMap("k", "v")));
        }
    }

    @Test
    @DisplayName("isEmpty and isNotEmpty are exact inverses")
    void isEmptyAndIsNotEmptyAreInverses() {
        List<Map<?, ?>> maps = Arrays.asList(null, Map.of(), Collections.singletonMap("k", "v"));
        for (Map<?, ?> map : maps) {
            assertEquals(MapUtil.isEmpty(map), !MapUtil.isNotEmpty(map));
        }
    }
}
