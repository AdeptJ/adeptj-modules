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

package com.adeptj.modules.data.jpa.util;

import com.adeptj.modules.data.jpa.SampleEntity;
import com.adeptj.modules.data.jpa.criteria.BaseCriteria;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link Predicates}. The JPA criteria API is fully mocked.
 */
@DisplayName("Predicates")
class PredicatesTest {

    private final CriteriaBuilder cb = mock(CriteriaBuilder.class);

    @SuppressWarnings("unchecked")
    private final Root<SampleEntity> root = mock(Root.class);

    @SuppressWarnings("unchecked")
    private final BaseCriteria<SampleEntity> criteria = mock(BaseCriteria.class);

    @Test
    @DisplayName("null criteria attributes produce no restrictions")
    void nullAttributesProduceNoRestrictions() {
        when(criteria.getCriteriaAttributes()).thenReturn(null);

        Predicate[] result = Predicates.from(cb, root, criteria);

        assertEquals(0, result.length);
        verifyNoInteractions(cb);
    }

    @Test
    @DisplayName("an empty attribute map produces no restrictions")
    void emptyAttributesProduceNoRestrictions() {
        when(criteria.getCriteriaAttributes()).thenReturn(Map.of());

        assertEquals(0, Predicates.from(cb, root, criteria).length);
        verifyNoInteractions(cb);
    }

    @Test
    @SuppressWarnings("unchecked")
    void oneEqualityPredicatePerAttribute() {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("id", 1L);
        attributes.put("name", "John");
        when(criteria.getCriteriaAttributes()).thenReturn(attributes);

        Path<Object> path = mock(Path.class);
        when(root.get(anyString())).thenReturn(path);
        Predicate predicate = mock(Predicate.class);
        // CriteriaBuilder.equal is overloaded on (Expression, Object) and (Expression, Expression);
        // the cast pins the stub to the (Expression, Object) form the production code calls.
        when(cb.equal(any(), (Object) any())).thenReturn(predicate);

        Predicate[] result = Predicates.from(cb, root, criteria);

        assertEquals(2, result.length);
        assertSame(predicate, result[0]);
        assertSame(predicate, result[1]);
        verify(cb, times(2)).equal(any(), (Object) any());
        verify(root).get("id");
        verify(root).get("name");
    }

    @Test
    @SuppressWarnings("unchecked")
    void eachAttributeIsBoundToItsOwnValue() {
        Map<String, Object> attributes = Map.of("email", "a@b.com");
        when(criteria.getCriteriaAttributes()).thenReturn(attributes);
        when(root.get(anyString())).thenReturn(mock(Path.class));
        Predicate predicate = mock(Predicate.class);
        when(cb.equal(any(), (Object) any())).thenReturn(predicate);

        Predicate[] result = Predicates.from(cb, root, criteria);

        assertArrayEquals(new Predicate[]{predicate}, result);
        verify(cb).equal(any(), org.mockito.ArgumentMatchers.eq("a@b.com"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aSingleAttributeQueryYieldsASinglePredicate() {
        when(criteria.getCriteriaAttributes()).thenReturn(Map.of("id", 42L));
        when(root.get("id")).thenReturn(mock(Path.class));
        when(cb.equal(any(), (Object) any())).thenReturn(mock(Predicate.class));

        assertEquals(1, Predicates.from(cb, root, criteria).length);
        verify(root).get("id");
    }
}
