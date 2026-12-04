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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link TupleCriteria} and its nested {@link TupleCriteria.TupleSelection}.
 */
@DisplayName("TupleCriteria")
class TupleCriteriaTest {

    @Nested
    @DisplayName("TupleSelection")
    class Selection {

        @Test
        void keepsAttributeNameAndAlias() {
            TupleCriteria.TupleSelection selection = new TupleCriteria.TupleSelection("firstName", "fname");
            assertEquals("firstName", selection.getAttributeName());
            assertEquals("fname", selection.getAlias());
        }

        @Test
        @DisplayName("a null alias is allowed")
        void nullAliasAllowed() {
            TupleCriteria.TupleSelection selection = new TupleCriteria.TupleSelection("firstName", null);
            assertEquals("firstName", selection.getAttributeName());
            assertNull(selection.getAlias());
        }

        @Test
        @DisplayName("a null attribute name is rejected")
        void nullAttributeNameRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new TupleCriteria.TupleSelection(null, "alias"));
            assertEquals("attributeName string can't be null!", thrown.getMessage());
        }

        @Test
        @DisplayName("an empty attribute name is rejected")
        void emptyAttributeNameRejected() {
            assertThrows(IllegalArgumentException.class,
                    () -> new TupleCriteria.TupleSelection("", "alias"));
        }
    }

    @Nested
    @DisplayName("builder")
    class Builder {

        @Test
        void aBareBuilderCarriesOnlyTheEntity() {
            TupleCriteria<SampleEntity> criteria = TupleCriteria.builder(SampleEntity.class).build();
            assertEquals(SampleEntity.class, criteria.getEntity());
            assertNull(criteria.getSelections());
            assertNull(criteria.getCriteriaAttributes());
        }

        @Test
        void selectionsKeepTheirOrder() {
            List<TupleCriteria.TupleSelection> selections = TupleCriteria.builder(SampleEntity.class)
                    .addSelection("id", "id")
                    .addSelection("firstName", "fname")
                    .addSelection("contact", "mobile")
                    .build()
                    .getSelections();
            assertEquals(3, selections.size());
            assertEquals("id", selections.get(0).getAttributeName());
            assertEquals("fname", selections.get(1).getAlias());
            assertEquals("mobile", selections.get(2).getAlias());
        }

        @Test
        void criteriaAttributesAndSelectionsCoexist() {
            TupleCriteria<SampleEntity> criteria = TupleCriteria.builder(SampleEntity.class)
                    .addSelection("firstName", "fname")
                    .addCriteriaAttribute("contact", "12345")
                    .build();
            assertEquals(1, criteria.getSelections().size());
            assertEquals("12345", criteria.getCriteriaAttributes().get("contact"));
        }

        @Test
        @DisplayName("addSelection validates the attribute name eagerly")
        void addSelectionValidates() {
            TupleCriteria.Builder<SampleEntity> builder = TupleCriteria.builder(SampleEntity.class);
            assertThrows(IllegalArgumentException.class, () -> builder.addSelection(null, "alias"));
        }

        @Test
        void aNullEntityClassIsRejectedOnBuild() {
            assertThrows(IllegalArgumentException.class,
                    () -> TupleCriteria.builder((Class<SampleEntity>) null).build());
        }
    }
}
