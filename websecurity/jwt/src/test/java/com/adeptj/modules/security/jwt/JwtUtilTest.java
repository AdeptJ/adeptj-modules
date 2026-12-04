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

package com.adeptj.modules.security.jwt;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link JwtUtil}.
 */
@DisplayName("JwtUtil")
class JwtUtilTest {

    private static final String EMPTY_MAP_MESSAGE = "Claims map can't be null or empty!!";

    @Nested
    @DisplayName("#assertClaims(Map)")
    class AssertClaims {

        @Test
        @DisplayName("a null claims map is rejected")
        void rejectsNullClaims() {
            IllegalArgumentException thrown =
                    assertThrows(IllegalArgumentException.class, () -> JwtUtil.assertClaims(null));
            assertEquals(EMPTY_MAP_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("an empty claims map is rejected")
        void rejectsEmptyClaims() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtUtil.assertClaims(Map.of()));
            assertEquals(EMPTY_MAP_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("an unmodifiable, populated claims map is accepted")
        void acceptsUnmodifiableClaims() {
            assertDoesNotThrow(() -> JwtUtil.assertClaims(Map.of("name", "AdeptJ")));
        }

        @ParameterizedTest(name = "blank String value [{0}] is rejected")
        @ValueSource(strings = {"", " ", "   ", "\t", "\n"})
        void rejectsBlankStringValues(String value) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtUtil.assertClaims(Map.of("name", value)));
            assertEquals("name can't be blank!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a null claim value is rejected")
        void rejectsNullValues() {
            Map<String, Object> claims = new HashMap<>();
            claims.put("sub", null);
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtUtil.assertClaims(claims));
            assertEquals("sub can't be null!!", thrown.getMessage());
        }

        @ParameterizedTest(name = "non String value {0} of type {1} is accepted")
        @CsvSource({
                "42, Integer",
                "true, Boolean",
                "1.5, Double"
        })
        void acceptsNonStringValues(String rawValue, String type) {
            Map<String, Object> claims = new HashMap<>();
            claims.put("value", switch (type) {
                case "Integer" -> Integer.valueOf(rawValue);
                case "Boolean" -> Boolean.valueOf(rawValue);
                default -> Double.valueOf(rawValue);
            });
            assertDoesNotThrow(() -> JwtUtil.assertClaims(claims));
        }

        @Test
        @DisplayName("Date and List claims are accepted, only String values are text checked")
        void acceptsDateAndListClaims() {
            Map<String, Object> claims = new HashMap<>();
            claims.put("exp", Date.from(Instant.now()));
            claims.put("groups", List.of());
            claims.put("emptyNonString", new Object() {
                @Override
                public String toString() {
                    return "";
                }
            });
            assertDoesNotThrow(() -> JwtUtil.assertClaims(claims));
        }

        @Test
        @DisplayName("an empty collection value passes because it is not a String")
        void emptyCollectionIsNotTreatedAsBlank() {
            assertDoesNotThrow(() -> JwtUtil.assertClaims(Collections.singletonMap("roles", List.of())));
        }
    }

    @Nested
    @DisplayName("#assertClaims(Map, String[])")
    class AssertMandatoryClaims {

        @Test
        @DisplayName("every mandatory claim present is accepted")
        void acceptsPresentMandatoryClaims() {
            Map<String, Object> claims = new HashMap<>();
            claims.put("sub", "rakesh");
            claims.put("iss", "AdeptJ Runtime");
            assertDoesNotThrow(() -> JwtUtil.assertClaims(claims, new String[]{"sub", "iss"}));
        }

        @Test
        @DisplayName("the first missing mandatory claim is reported by name")
        void reportsMissingMandatoryClaim() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtUtil.assertClaims(Map.of("sub", "rakesh"), new String[]{"sub", "iss"}));
            assertEquals("JWT claim [iss] not found in claims map!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a claim key that is present with a null value fails the value check first")
        void nullValueFailsBeforeThePresenceCheck() {
            Map<String, Object> claims = new HashMap<>();
            claims.put("sub", null);
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtUtil.assertClaims(claims, new String[]{"sub"}));
            assertEquals("sub can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("the map emptiness check wins over the mandatory claim check")
        void emptinessWins() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JwtUtil.assertClaims(Map.of(), new String[]{"sub"}));
            assertEquals(EMPTY_MAP_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("no mandatory claims means only the value checks apply")
        void noMandatoryClaims() {
            assertDoesNotThrow(() -> JwtUtil.assertClaims(Map.of("custom", "value"), new String[0]));
        }

        @Test
        @DisplayName("a mandatory claim holding a non String value only needs to be present")
        void nonStringMandatoryClaimOnlyNeedsToBePresent() {
            Map<String, Object> claims = new HashMap<>();
            claims.put("sub", "rakesh");
            claims.put("exp", Date.from(Instant.parse("2030-01-01T00:00:00Z")));
            assertDoesNotThrow(() -> JwtUtil.assertClaims(claims, new String[]{"sub", "exp"}));
        }
    }
}
