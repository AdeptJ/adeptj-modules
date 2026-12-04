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

package com.adeptj.modules.data.jpa.query;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for the {@link QueryParam} implementations.
 */
@DisplayName("query parameters")
class QueryParamTest {

    @Nested
    @DisplayName("NamedParam")
    class Named {

        @Test
        void keepsNameAndValue() {
            NamedParam param = new NamedParam("email", "a@b.com");
            assertEquals("email", param.getName());
            assertEquals("a@b.com", param.getValue());
        }

        @Test
        void isAQueryParam() {
            assertInstanceOf(QueryParam.class, new NamedParam("n", 1));
        }

        @Test
        void retainsTheExactValueInstance() {
            Object value = new Object();
            assertSame(value, new NamedParam("n", value).getValue());
        }

        @Test
        @DisplayName("a null value is rejected: Validate.notNull throws NullPointerException")
        void nullValueIsRejected() {
            NullPointerException thrown = assertThrows(NullPointerException.class, () -> new NamedParam("n", null));
            assertEquals("Query bind parameter value can't be null!", thrown.getMessage());
        }

        @Test
        void nullNameIsRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new NamedParam(null, "v"));
            assertEquals("Query bind parameter name can't be null or empty!", thrown.getMessage());
        }

        @Test
        void emptyNameIsRejected() {
            assertThrows(IllegalArgumentException.class, () -> new NamedParam("", "v"));
        }

        @Test
        @DisplayName("a whitespace name is not considered empty by the validation used")
        void blankNameIsAccepted() {
            assertEquals(" ", new NamedParam(" ", "v").getName());
        }
    }

    @Nested
    @DisplayName("PositionalParam")
    class Positional {

        @ParameterizedTest(name = "position {0} is accepted")
        @ValueSource(ints = {1, 2, 42})
        void positionsFromOneUpwardsAreAccepted(int position) {
            assertEquals(position, new PositionalParam(position, "v").getPosition());
        }

        @ParameterizedTest(name = "position {0} is rejected")
        @CsvSource({"0", "-1", "-100"})
        void nonPositivePositionsAreRejected(int position) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new PositionalParam(position, "v"));
            assertEquals("Query bind parameter position must be greater than zero!", thrown.getMessage());
        }

        @Test
        void keepsTheValue() {
            assertEquals(10L, new PositionalParam(1, 10L).getValue());
        }

        @Test
        void nullValueIsRejected() {
            assertThrows(NullPointerException.class, () -> new PositionalParam(1, null));
        }
    }

    @Nested
    @DisplayName("InParam")
    class In {

        @Test
        void isANamedParamWithAType() {
            InParam param = new InParam("n1", 5, Integer.class);
            assertInstanceOf(NamedParam.class, param);
            assertEquals("n1", param.getName());
            assertEquals(5, param.getValue());
            assertEquals(Integer.class, param.getType());
        }

        @Test
        @DisplayName("inherits the name and value validation of NamedParam")
        void inheritsNameAndValueValidation() {
            // the value check comes from Validate.notNull, the name check from Validate.isTrue
            assertThrows(NullPointerException.class, () -> new InParam("n", null, Integer.class));
            assertThrows(IllegalArgumentException.class, () -> new InParam(null, 1, Integer.class));
        }

        @Test
        @DisplayName("a null type is not validated")
        void nullTypeIsAllowed() {
            assertEquals(null, new InParam("n", 1, null).getType());
        }
    }

    @Nested
    @DisplayName("OutParam")
    class Out {

        @Test
        void keepsNameAndType() {
            OutParam param = new OutParam("result", Integer.class);
            assertEquals("result", param.getName());
            assertEquals(Integer.class, param.getType());
        }

        @Test
        @DisplayName("OutParam is not a QueryParam: it carries no value")
        void isNotAQueryParam() {
            assertFalse(QueryParam.class.isAssignableFrom(OutParam.class));
        }

        @Test
        void nullsAreNotValidated() {
            assertEquals(null, new OutParam(null, null).getName());
        }
    }

    @Test
    @DisplayName("QueryType distinguishes native SQL from JPQL")
    void queryTypeHasTwoValues() {
        assertEquals(2, QueryType.values().length);
        assertInstanceOf(QueryType.class, QueryType.valueOf("JPA"));
        assertInstanceOf(QueryType.class, QueryType.valueOf("NATIVE"));
    }
}
