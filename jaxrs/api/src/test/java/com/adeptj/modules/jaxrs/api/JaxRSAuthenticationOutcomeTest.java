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

package com.adeptj.modules.jaxrs.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static com.adeptj.modules.jaxrs.api.JaxRSConstants.JWT_CLAIM_ROLES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JaxRSAuthenticationOutcome}.
 */
@DisplayName("JaxRSAuthenticationOutcome")
class JaxRSAuthenticationOutcomeTest {

    private final JaxRSAuthenticationOutcome outcome = new JaxRSAuthenticationOutcome();

    @Nested
    @DisplayName("#addJwtClaim(String, Object)")
    class AddJwtClaim {

        @Test
        @DisplayName("stores a normal claim")
        void storesNormalClaim() {
            outcome.addJwtClaim("username", "alice");

            assertEquals("alice", outcome.get("username"));
            assertEquals(1, outcome.size());
        }

        @Test
        @DisplayName("any Object value is accepted, the Map keeps the value's own type")
        void acceptsAnyValueType() {
            outcome.addJwtClaim("string", "alice")
                    .addJwtClaim("number", 42)
                    .addJwtClaim("boolean", true)
                    .addJwtClaim("roles", Set.of("admin"));

            assertEquals("alice", outcome.get("string"));
            assertEquals(42, outcome.get("number"));
            assertEquals(true, outcome.get("boolean"));
            assertInstanceOf(Set.class, outcome.get("roles"));
        }

        @Test
        @DisplayName("the claim name null is silently skipped")
        void nullNameIsSkipped() {
            outcome.addJwtClaim(null, "value");

            assertTrue(outcome.isEmpty());
        }

        @Test
        @DisplayName("an empty claim name is silently skipped")
        void emptyNameIsSkipped() {
            outcome.addJwtClaim("", "value");

            assertTrue(outcome.isEmpty());
        }

        @Test
        @DisplayName("a null claim value is silently skipped")
        void nullValueIsSkipped() {
            outcome.addJwtClaim("claim", null);

            assertTrue(outcome.isEmpty());
            assertFalse(outcome.containsKey("claim"));
        }

        @Test
        @DisplayName("null name and null value together are skipped")
        void nullNameAndValueAreSkipped() {
            outcome.addJwtClaim(null, null);

            assertTrue(outcome.isEmpty());
        }

        @Test
        @DisplayName("an empty string value IS stored, only the name is guarded against emptiness")
        void emptyValueIsStored() {
            outcome.addJwtClaim("claim", "");

            assertEquals(1, outcome.size());
            assertEquals("", outcome.get("claim"));
        }

        @ParameterizedTest(name = "claim name [{0}] is kept")
        @ValueSource(strings = {" ", "sub", "some.deep.claim", "roles"})
        @DisplayName("whitespace and reserved looking names are not special cased")
        void suspiciousNamesAreKept(String name) {
            outcome.addJwtClaim(name, "v");

            assertTrue(outcome.containsKey(name));
        }

        @Test
        @DisplayName("a repeated name overwrites the previous value")
        void overwritesExistingName() {
            outcome.addJwtClaim("sub", "alice").addJwtClaim("sub", "bob");

            assertEquals("bob", outcome.get("sub"));
            assertEquals(1, outcome.size());
        }

        @Test
        @DisplayName("returns the same instance so calls can be chained")
        void isFluent() {
            assertSame(outcome, outcome.addJwtClaim("a", 1));
            assertSame(outcome, outcome.addJwtClaim("b", 2).addJwtClaim("c", 3));
            assertEquals(3, outcome.size());
        }
    }

    @Nested
    @DisplayName("#addRolesJwtClaim(Set)")
    class AddRolesJwtClaim {

        @Test
        @DisplayName("stores the roles under the 'roles' claim")
        void storesUnderRolesClaim() {
            Set<String> roles = Set.of("admin", "developer");

            outcome.addRolesJwtClaim(roles);

            assertEquals(1, outcome.size());
            assertSame(roles, outcome.get(JWT_CLAIM_ROLES));
            assertEquals("roles", JWT_CLAIM_ROLES);
        }

        @Test
        @DisplayName("a null role set is skipped")
        void nullRolesAreSkipped() {
            outcome.addRolesJwtClaim(null);

            assertTrue(outcome.isEmpty());
            assertFalse(outcome.containsKey(JWT_CLAIM_ROLES));
        }

        @Test
        @DisplayName("an empty role set is skipped")
        void emptyRolesAreSkipped() {
            outcome.addRolesJwtClaim(Collections.emptySet());

            assertTrue(outcome.isEmpty());
        }

        @Test
        @DisplayName("a single role set is kept as given, Set implementation is not copied")
        @SuppressWarnings("unchecked")
        void setImplementationIsPreserved() {
            Set<String> roles = new TreeSet<>(List.of("zeta", "alpha"));

            outcome.addRolesJwtClaim(roles);

            Set<String> stored = (Set<String>) outcome.get(JWT_CLAIM_ROLES);
            assertSame(roles, stored);
            assertEquals(List.of("alpha", "zeta"), List.copyOf(stored));
        }

        @Test
        @DisplayName("a later call replaces the earlier roles")
        void replacesPreviousRoles() {
            outcome.addRolesJwtClaim(new HashSet<>(List.of("admin")));
            outcome.addRolesJwtClaim(new LinkedHashSet<>(List.of("manager")));

            assertEquals(Set.of("manager"), outcome.get(JWT_CLAIM_ROLES));
            assertEquals(1, outcome.size());
        }

        @Test
        @DisplayName("returns the same instance so calls can be chained")
        void isFluent() {
            assertSame(outcome, outcome.addRolesJwtClaim(Set.of("admin")));
        }

        @Test
        @DisplayName("roles and ordinary claims coexist")
        void coexistsWithOtherClaims() {
            outcome.addJwtClaim("sub", "alice").addRolesJwtClaim(Set.of("admin")).addJwtClaim("iss", "adeptj");

            assertEquals(3, outcome.size());
            assertEquals("alice", outcome.get("sub"));
            assertEquals("adeptj", outcome.get("iss"));
            assertEquals(Set.of("admin"), outcome.get(JWT_CLAIM_ROLES));
        }
    }

    @Nested
    @DisplayName("map contract")
    class MapContract {

        @Test
        @DisplayName("is a HashMap of String to Object")
        void isAHashMap() {
            assertInstanceOf(HashMap.class, outcome);
            assertInstanceOf(Map.class, outcome);
        }

        @Test
        @DisplayName("is Serializable with a fixed serialVersionUID")
        void isSerializableWithStableId() throws Exception {
            assertInstanceOf(Serializable.class, outcome);
            java.lang.reflect.Field field = JaxRSAuthenticationOutcome.class
                    .getDeclaredField("serialVersionUID");
            field.setAccessible(true);
            assertEquals(7103662084651804227L, field.getLong(null));
        }

        @Test
        @DisplayName("plain Map puts are still possible, the class adds no validation of its own")
        void plainPutStillWorks() {
            outcome.put("direct", "value");

            assertEquals("value", outcome.get("direct"));
        }

        @Test
        @DisplayName("remove/clear behave as in any HashMap")
        void standardMapOperations() {
            outcome.addJwtClaim("a", 1).addJwtClaim("b", 2);

            assertEquals(1, outcome.remove("a"));
            assertNull(outcome.get("a"));
            outcome.clear();
            assertTrue(outcome.isEmpty());
        }
    }
}
