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

package com.adeptj.modules.data.jpa.criteria;

import com.adeptj.modules.data.jpa.SampleEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ReadCriteria} and its {@link ReadCriteria.Builder}.
 */
@DisplayName("ReadCriteria")
class ReadCriteriaTest {

    @Nested
    @DisplayName("defaults")
    class Defaults {

        @Test
        void aBareBuilderCarriesOnlyTheEntity() {
            ReadCriteria<SampleEntity> criteria = ReadCriteria.builder(SampleEntity.class).build();
            assertEquals(SampleEntity.class, criteria.getEntity());
            assertNull(criteria.getCriteriaAttributes());
            assertNull(criteria.getPosParams());
            assertEquals(0, criteria.getStartPos());
            assertEquals(0, criteria.getMaxResult());
        }
    }

    @Nested
    @DisplayName("#addCriteriaAttribute")
    class CriteriaAttributes {

        @Test
        void collectsAttributesInOrder() {
            Map<String, Object> attributes = ReadCriteria.builder(SampleEntity.class)
                    .addCriteriaAttribute("name", "John")
                    .addCriteriaAttribute("id", 10L)
                    .build()
                    .getCriteriaAttributes();
            assertEquals(2, attributes.size());
            assertEquals("John", attributes.get("name"));
            assertEquals(10L, attributes.get("id"));
        }

        @Test
        void lastValueWinsForARepeatedAttribute() {
            Map<String, Object> attributes = ReadCriteria.builder(SampleEntity.class)
                    .addCriteriaAttribute("name", "first")
                    .addCriteriaAttribute("name", "second")
                    .build()
                    .getCriteriaAttributes();
            assertEquals(1, attributes.size());
            assertEquals("second", attributes.get("name"));
        }

        @Test
        void nullValuesAreAllowedAsAttributeValues() {
            Map<String, Object> attributes = ReadCriteria.builder(SampleEntity.class)
                    .addCriteriaAttribute("name", null)
                    .build()
                    .getCriteriaAttributes();
            assertTrue(attributes.containsKey("name"));
            assertNull(attributes.get("name"));
        }
    }

    @Nested
    @DisplayName("#addPosParam / #addPosParams")
    class PositionalParameters {

        @Test
        void addPosParamAppendsInCallOrder() {
            assertEquals(2, ReadCriteria.builder(SampleEntity.class)
                    .addPosParam("a")
                    .addPosParam(1)
                    .build()
                    .getPosParams()
                    .size());
        }

        @Test
        void addPosParamsAppendsAllValues() {
            assertEquals("c", ReadCriteria.builder(SampleEntity.class)
                    .addPosParams("a", "b")
                    .addPosParam("c")
                    .build()
                    .getPosParams()
                    .get(2));
        }

        @Test
        void varargsCanAppendSeveralAtOnce() {
            assertEquals(3, ReadCriteria.builder(SampleEntity.class)
                    .addPosParams("x", "y", "z")
                    .build()
                    .getPosParams()
                    .size());
        }

        @Test
        void posParamsStayNullWhenNothingIsAdded() {
            assertNull(ReadCriteria.builder(SampleEntity.class).build().getPosParams());
        }
    }

    @Nested
    @DisplayName("pagination")
    class Pagination {

        @Test
        void startPosAndMaxResultAreCarriedThrough() {
            ReadCriteria<SampleEntity> criteria = ReadCriteria.builder(SampleEntity.class)
                    .startPos(50)
                    .maxResult(25)
                    .build();
            assertEquals(50, criteria.getStartPos());
            assertEquals(25, criteria.getMaxResult());
        }

        @Test
        void theLastCallWins() {
            ReadCriteria<SampleEntity> criteria = ReadCriteria.builder(SampleEntity.class)
                    .startPos(10)
                    .startPos(20)
                    .maxResult(5)
                    .maxResult(15)
                    .build();
            assertEquals(20, criteria.getStartPos());
            assertEquals(15, criteria.getMaxResult());
        }

        @Test
        void negativeValuesAreNotRejectedByTheBuilder() {
            ReadCriteria<SampleEntity> criteria = ReadCriteria.builder(SampleEntity.class)
                    .startPos(-1)
                    .maxResult(-5)
                    .build();
            assertEquals(-1, criteria.getStartPos());
            assertEquals(-5, criteria.getMaxResult());
        }
    }

    @Nested
    @DisplayName("#builder(Class) validation")
    class Validation {

        @Test
        void aNullEntityClassIsRejectedOnBuild() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> ReadCriteria.builder((Class<SampleEntity>) null).build());
            assertEquals("Entity class cannot be null!", thrown.getMessage());
        }
    }

    @Test
    @DisplayName("build() hands out the builder's own collections, so later mutations leak in")
    void buildSharesTheBuilderCollections() {
        ReadCriteria.Builder<SampleEntity> builder = ReadCriteria.builder(SampleEntity.class)
                .addCriteriaAttribute("name", "John");
        ReadCriteria<SampleEntity> first = builder.build();
        builder.addCriteriaAttribute("id", 99L);
        // build() assigns the builder's HashMap reference rather than copying it
        assertEquals(2, first.getCriteriaAttributes().size());
        assertSame(first.getCriteriaAttributes(), builder.build().getCriteriaAttributes());
    }
}
