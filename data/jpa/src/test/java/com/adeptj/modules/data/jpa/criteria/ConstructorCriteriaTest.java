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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link ConstructorCriteria}, used for JPQL DTO projections.
 */
@DisplayName("ConstructorCriteria")
class ConstructorCriteriaTest {

    /**
     * Stands in for a DTO projected from the entity constructor expression.
     */
    private record UserDto(Long id, String name) {
    }

    @Test
    void aBareBuilderCarriesEntityAndConstructorClass() {
        ConstructorCriteria<SampleEntity, UserDto> criteria =
                ConstructorCriteria.builder(SampleEntity.class, UserDto.class).build();
        assertEquals(SampleEntity.class, criteria.getEntity());
        assertEquals(UserDto.class, criteria.getConstructorClass());
        assertNull(criteria.getSelections());
        assertNull(criteria.getCriteriaAttributes());
    }

    @Test
    void addSelectionAppendsInOrder() {
        List<String> selections = ConstructorCriteria.builder(SampleEntity.class, UserDto.class)
                .addSelection("id")
                .addSelection("name")
                .build()
                .getSelections();
        assertEquals(List.of("id", "name"), selections);
    }

    @Test
    void addSelectionsAcceptsVarargs() {
        List<String> selections = ConstructorCriteria.builder(SampleEntity.class, UserDto.class)
                .addSelections("id", "name")
                .addSelection("extra")
                .build()
                .getSelections();
        assertEquals(List.of("id", "name", "extra"), selections);
    }

    @Test
    @DisplayName("no de-duplication is applied to repeated selections")
    void repeatedSelectionsAreKept() {
        List<String> selections = ConstructorCriteria.builder(SampleEntity.class, UserDto.class)
                .addSelections("id", "id")
                .build()
                .getSelections();
        assertEquals(2, selections.size());
    }

    @Test
    void criteriaAttributesAreCollected() {
        ConstructorCriteria<SampleEntity, UserDto> criteria = ConstructorCriteria
                .builder(SampleEntity.class, UserDto.class)
                .addCriteriaAttribute("name", "John")
                .build();
        assertEquals("John", criteria.getCriteriaAttributes().get("name"));
    }

    @Test
    @DisplayName("a null DTO class is tolerated: only the entity class is validated")
    void nullConstructorClassIsNotValidated() {
        ConstructorCriteria<SampleEntity, Object> criteria =
                ConstructorCriteria.builder(SampleEntity.class, (Class<Object>) null).build();
        assertNull(criteria.getConstructorClass());
        assertEquals(SampleEntity.class, criteria.getEntity());
    }

    @Test
    void aNullEntityClassIsRejectedOnBuild() {
        assertThrows(IllegalArgumentException.class,
                () -> ConstructorCriteria.builder((Class<SampleEntity>) null, UserDto.class).build());
    }
}
