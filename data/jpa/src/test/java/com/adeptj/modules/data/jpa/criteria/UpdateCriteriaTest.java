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
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link UpdateCriteria}.
 */
@DisplayName("UpdateCriteria")
class UpdateCriteriaTest {

    @Test
    void aBareBuilderProducesAnEmptyCriteria() {
        UpdateCriteria<SampleEntity> criteria = UpdateCriteria.builder(SampleEntity.class).build();
        assertEquals(SampleEntity.class, criteria.getEntity());
        assertNull(criteria.getCriteriaAttributes());
        assertNull(criteria.getUpdateAttributes());
    }

    @Test
    void criteriaAndUpdateAttributesAreKeptSeparate() {
        UpdateCriteria<SampleEntity> criteria = UpdateCriteria.builder(SampleEntity.class)
                .addCriteriaAttribute("id", 7L)
                .addUpdateAttribute("name", "Renamed")
                .build();
        Map<String, Object> where = criteria.getCriteriaAttributes();
        Map<String, Object> set = criteria.getUpdateAttributes();
        assertEquals(1, where.size());
        assertEquals(7L, where.get("id"));
        assertEquals(1, set.size());
        assertEquals("Renamed", set.get("name"));
    }

    @Test
    @DisplayName("the same attribute name may appear in both the where and the set part")
    void sameAttributeInBothParts() {
        UpdateCriteria<SampleEntity> criteria = UpdateCriteria.builder(SampleEntity.class)
                .addCriteriaAttribute("name", "old")
                .addUpdateAttribute("name", "new")
                .build();
        assertEquals("old", criteria.getCriteriaAttributes().get("name"));
        assertEquals("new", criteria.getUpdateAttributes().get("name"));
    }

    @Test
    void repeatedUpdateAttributeOverwrites() {
        Map<String, Object> set = UpdateCriteria.builder(SampleEntity.class)
                .addUpdateAttribute("name", "first")
                .addUpdateAttribute("name", "second")
                .build()
                .getUpdateAttributes();
        assertEquals(1, set.size());
        assertEquals("second", set.get("name"));
    }

    @Test
    void nullUpdateValuesAreAllowed() {
        Map<String, Object> set = UpdateCriteria.builder(SampleEntity.class)
                .addUpdateAttribute("name", null)
                .build()
                .getUpdateAttributes();
        assertEquals(1, set.size());
        assertNull(set.get("name"));
    }

    @Test
    void aNullEntityClassIsRejectedOnBuild() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> UpdateCriteria.builder((Class<SampleEntity>) null).build());
        assertEquals("Entity class cannot be null!", thrown.getMessage());
    }
}
