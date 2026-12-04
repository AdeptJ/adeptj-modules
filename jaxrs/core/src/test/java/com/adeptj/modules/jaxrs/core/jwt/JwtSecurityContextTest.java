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

package com.adeptj.modules.jaxrs.core.jwt;

import com.adeptj.modules.jaxrs.api.JaxRSConstants;
import com.adeptj.modules.security.jwt.JwtClaims;
import jakarta.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.Vector;

import static com.adeptj.modules.jaxrs.api.JaxRSConstants.JWT_CLAIM_ROLES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JwtSecurityContext}.
 */
@DisplayName("JwtSecurityContext")
class JwtSecurityContextTest {

    @Nested
    @DisplayName("#getUserPrincipal()")
    class UserPrincipal {

        @Test
        @DisplayName("wraps the claims in a JwtPrincipal named after the subject")
        void wrapsClaimsInJwtPrincipal() {
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, List.of("admin")), false);

            JwtPrincipal principal = context.getUserPrincipal();
            assertNotNull(principal);
            assertEquals("alice", principal.getName());
        }

        @Test
        @DisplayName("returns the same principal instance on every call")
        void returnsSameInstance() {
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, List.of("admin")), true);

            assertSame(context.getUserPrincipal(), context.getUserPrincipal());
        }

        @Test
        @DisplayName("a Jwt with no sub claim produces an unnamed principal")
        void noSubjectProducesUnnamedPrincipal() {
            JwtSecurityContext context = new JwtSecurityContext(new JwtClaims(new HashMap<>()), false);

            assertNull(context.getUserPrincipal().getName());
        }

        @Test
        @DisplayName("the principal exposes the full claims map")
        void principalCarriesAllClaims() {
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, List.of("admin", "developer")),
                    false);

            Map<String, Object> claims = context.getUserPrincipal().getClaims();
            assertEquals("alice", claims.get("sub"));
            assertEquals(List.of("admin", "developer"), claims.get(JWT_CLAIM_ROLES));
        }
    }

    @Nested
    @DisplayName("#isUserInRole(String)")
    class IsUserInRole {

        @ParameterizedTest(name = "roles {0} contains ''{1}'' -> {2}")
        @CsvSource({
                "admin, admin, true",
                "admin, developer, false",
                "admin|developer, developer, true",
                "admin|developer, admin, true",
                "admin|developer, manager, false"
        })
        @DisplayName("matches a String claim deserialized as an ArrayList")
        void matchesRolesHeldInAList(String roles, String queried, boolean expected) {
            List<String> parsed = new ArrayList<>(Arrays.asList(roles.split("\\|")));
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, parsed), false);

            assertEquals(expected, context.isUserInRole(queried));
        }

        @ParameterizedTest(name = "{0} collection implementation is supported")
        @ValueSource(strings = {"arrayList", "linkedList", "hashSet", "linkedHashSet", "treeSet", "vector",
                "arrayDeque", "singleton"})
        @DisplayName("any java.util.Collection implementation is honoured, not just ArrayList")
        void supportsEveryCollectionImplementation(String flavour) {
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, roles(flavour)), false);

            assertTrue(context.isUserInRole("admin"));
            assertFalse(context.isUserInRole("nobody"));
        }

        @Test
        @DisplayName("a missing roles claim denies every role")
        void missingRolesClaimDenies() {
            JwtSecurityContext context = new JwtSecurityContext(
                    new JwtClaims(new HashMap<>(Map.of("sub", "alice"))), false);

            assertFalse(context.isUserInRole("admin"));
        }

        @Test
        @DisplayName("a null roles claim denies every role")
        void nullRolesClaimDenies() {
            Map<String, Object> raw = new HashMap<>();
            raw.put(JWT_CLAIM_ROLES, null);
            JwtSecurityContext context = new JwtSecurityContext(new JwtClaims(raw), false);

            assertFalse(context.isUserInRole("admin"));
        }

        @ParameterizedTest(name = "non collection roles value [{0}] denies access")
        @CsvSource({"admin, admin", "'', ''", "42, 42"})
        @DisplayName("a single String/number roles claim is NOT treated as a role")
        void nonCollectionRolesAreRejected(String value, String queried) {
            Map<String, Object> raw = new HashMap<>();
            raw.put(JWT_CLAIM_ROLES, "42".equals(value) ? (Object) 42 : value);
            JwtSecurityContext context = new JwtSecurityContext(new JwtClaims(raw), false);

            assertFalse(context.isUserInRole(queried));
        }

        @Test
        @DisplayName("querying a null role against a null-containing collection")
        void nullRoleQuery() {
            List<String> roles = new ArrayList<>();
            roles.add(null);
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, roles), false);

            assertTrue(context.isUserInRole(null));
        }

        @Test
        @DisplayName("an empty roles collection denies everything")
        void emptyRolesDenyEverything() {
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, Collections.emptyList()), false);

            assertFalse(context.isUserInRole("admin"));
        }

        @Test
        @DisplayName("role matching is case sensitive")
        void isCaseSensitive() {
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, List.of("ADMIN")), false);

            assertFalse(context.isUserInRole("admin"));
            assertTrue(context.isUserInRole("ADMIN"));
        }

        private Collection<?> roles(String flavour) {
            switch (flavour) {
                case "linkedList":
                    return new java.util.LinkedList<>(List.of("admin"));
                case "hashSet":
                    return new HashSet<>(List.of("admin"));
                case "linkedHashSet":
                    return new LinkedHashSet<>(List.of("admin"));
                case "treeSet":
                    return new TreeSet<>(List.of("admin"));
                case "vector":
                    return new Vector<>(List.of("admin"));
                case "arrayDeque":
                    return new ArrayDeque<>(List.of("admin"));
                case "singleton":
                    return Collections.singleton("admin");
                default:
                    return new ArrayList<>(List.of("admin"));
            }
        }
    }

    @Nested
    @DisplayName("#isSecure()")
    class IsSecure {

        @ParameterizedTest(name = "httpsRequest={0}")
        @CsvSource({"true, true", "false, false"})
        void reflectsTheConstructorFlag(boolean httpsRequest, boolean expected) {
            assertEquals(expected, new JwtSecurityContext(claims("alice", false, List.of()), httpsRequest).isSecure());
        }
    }

    @Nested
    @DisplayName("#getAuthenticationScheme()")
    class AuthenticationScheme {

        @Test
        @DisplayName("always reports the TOKEN scheme")
        void reportsTokenScheme() {
            assertEquals("TOKEN", new JwtSecurityContext(claims("alice", false, List.of()), false)
                    .getAuthenticationScheme());
        }

        @Test
        @DisplayName("is the shared JaxRSConstants.AUTH_SCHEME_TOKEN value")
        void isTheSharedConstant() {
            assertEquals(JaxRSConstants.AUTH_SCHEME_TOKEN,
                    new JwtSecurityContext(claims("alice", false, List.of()), false).getAuthenticationScheme());
        }
    }

    @Nested
    @DisplayName("type contract")
    class TypeContract {

        @Test
        void implementsJaxRsSecurityContext() {
            JwtSecurityContext context = new JwtSecurityContext(claims("alice", false, List.of()), false);

            assertInstanceOf(SecurityContext.class, context);
            assertInstanceOf(JwtPrincipal.class, context.getUserPrincipal());
        }

        @Test
        void getUserPrincipalIsAssignableWithoutCasting() {
            SecurityContext context = new JwtSecurityContext(claims("alice", false, List.of()), false);

            assertEquals("alice", ((JwtSecurityContext) context).getUserPrincipal().getName());
        }
    }

    private static JwtClaims claims(String subject, boolean expired, Collection<?> roles) {
        Map<String, Object> raw = new HashMap<>();
        raw.put("sub", subject);
        raw.put(JWT_CLAIM_ROLES, roles);
        JwtClaims claims = new JwtClaims(raw);
        claims.setExpired(expired);
        return claims;
    }
}
