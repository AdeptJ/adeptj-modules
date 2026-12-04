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
 * Tests for {@link DeleteCriteria}.
 */
@DisplayName("DeleteCriteria")
class DeleteCriteriaTest {

    @Test
    void aBareBuilderCarriesOnlyTheEntity() {
        DeleteCriteria<SampleEntity> criteria = DeleteCriteria.builder(SampleEntity.class).build();
        assertEquals(SampleEntity.class, criteria.getEntity());
        assertNull(criteria.getCriteriaAttributes());
    }

    @Test
    void collectsCriteriaAttributes() {
        Map<String, Object> attributes = DeleteCriteria.builder(SampleEntity.class)
                .addCriteriaAttribute("id", 42L)
                .addCriteriaAttribute("name", "John")
                .build()
                .getCriteriaAttributes();
        assertEquals(2, attributes.size());
        assertEquals(42L, attributes.get("id"));
        assertEquals("John", attributes.get("name"));
    }

    @Test
    void repeatedAttributeOverwrites() {
        Map<String, Object> attributes = DeleteCriteria.builder(SampleEntity.class)
                .addCriteriaAttribute("id", 1L)
                .addCriteriaAttribute("id", 2L)
                .build()
                .getCriteriaAttributes();
        assertEquals(1, attributes.size());
        assertEquals(2L, attributes.get("id"));
    }

    @Test
    void aNullEntityClassIsRejectedOnBuild() {
        assertThrows(IllegalArgumentException.class,
                () -> DeleteCriteria.builder((Class<SampleEntity>) null).build());
    }
}
