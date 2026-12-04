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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EmptySource;
import org.junit.jupiter.params.provider.NullSource;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CollectionUtil}.
 */
@DisplayName("CollectionUtil")
class CollectionUtilTest {

    @ParameterizedTest(name = "size of {0} collection is 0")
    @NullSource
    @EmptySource
    void nullOrEmptyCollectionHasZeroSize(Collection<Object> collection) {
        assertEquals(0, CollectionUtil.size(collection));
    }

    @ParameterizedTest(name = "size of collection with {0} elements is {0}")
    @CsvSource({"1", "3", "100"})
    void nonEmptyCollectionHasRealSize(int elements) {
        List<String> list = java.util.stream.IntStream.range(0, elements).mapToObj(String::valueOf).toList();
        assertEquals(elements, CollectionUtil.size(list));
    }

    @ParameterizedTest
    @NullSource
    @EmptySource
    void nullOrEmptyCollectionIsEmpty(Collection<Object> collection) {
        assertTrue(CollectionUtil.isEmpty(collection));
        assertFalse(CollectionUtil.isNotEmpty(collection));
    }

    @Test
    void nonEmptyCollectionIsNotEmpty() {
        assertTrue(CollectionUtil.isNotEmpty(List.of("a")));
        assertFalse(CollectionUtil.isEmpty(List.of("a")));
    }

    @Test
    void sizeMatchesCollectionSizeContract() {
        Collection<Integer> collection = List.of(1, 2, 3);
        assertEquals(collection.size(), CollectionUtil.size(collection));
    }
}
