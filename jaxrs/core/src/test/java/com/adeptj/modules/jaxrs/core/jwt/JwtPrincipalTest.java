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

import com.adeptj.modules.security.jwt.JwtClaims;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JwtPrincipal}.
 *
 * <p>{@link JwtClaims} is a plain POJO, so real claim objects are used instead of mocks.</p>
 */
@DisplayName("JwtPrincipal")
class JwtPrincipalTest {

    @Nested
    @DisplayName("#getName()")
    class GetName {

        @ParameterizedTest(name = "sub claim [{0}] -> name [{1}]")
        @CsvSource({
                "alice, alice",
                "'', ''",
                "irakeshk@outlook.com, irakeshk@outlook.com",
                "'uid=1,ou=system', 'uid=1,ou=system'"
        })
        void nameIsTheSubjectClaim(String subject, String expected) {
            assertEquals(expected, new JwtPrincipal(claims(subject, false)).getName());
        }

        @Test
        @DisplayName("a missing sub claim makes the principal unnamed")
        void missingSubjectYieldsNullName() {
            assertNull(new JwtPrincipal(new JwtClaims(new HashMap<>())).getName());
        }

        @Test
        @DisplayName("getName is a plain read of the claims map, repeated calls are stable")
        void isRepeatable() {
            JwtPrincipal principal = new JwtPrincipal(claims("alice", false));

            assertEquals(principal.getName(), principal.getName());
        }

        @Test
        @DisplayName("a non String sub claim makes getName throw ClassCastException")
        void nonStringSubjectClaimBreaksGetName() {
            Map<String, Object> raw = new HashMap<>();
            raw.put("sub", 42);

            assertThrows(ClassCastException.class, () -> new JwtPrincipal(new JwtClaims(raw)).getName());
        }
    }

    @Nested
    @DisplayName("#getClaims() / #isHoldingExpiredJwt()")
    class ClaimsAccess {

        @Test
        @DisplayName("getClaims exposes the very map the JwtClaims wraps")
        void exposesWrappedMapInstance() {
            Map<String, Object> raw = new HashMap<>();
            raw.put("sub", "alice");
            JwtPrincipal principal = new JwtPrincipal(new JwtClaims(raw));

            assertSame(raw, principal.getClaims());
        }

        @Test
        @DisplayName("an empty claims map is exposed as an empty map, not null")
        void emptyClaimsAreEmptyNotNull() {
            assertTrue(new JwtPrincipal(new JwtClaims(new HashMap<>())).getClaims().isEmpty());
        }

        @ParameterizedTest(name = "expired={0}")
        @CsvSource({"true, true", "false, false"})
        void expiryFlagIsDelegated(boolean expired, boolean expected) {
            assertEquals(expected, new JwtPrincipal(claims("alice", expired)).isHoldingExpiredJwt());
        }
    }

    @Nested
    @DisplayName("#equals(Object) / #hashCode()")
    class Equality {

        @Test
        @DisplayName("equal for two principals with the same subject, expiry is irrelevant")
        void equalForSameSubject() {
            assertEquals(new JwtPrincipal(claims("alice", false)), new JwtPrincipal(claims("alice", true)));
        }

        @ParameterizedTest(name = "''{0}'' is not ''{1}''")
        @CsvSource({"alice, bob", "'', alice", "Alice, alice"})
        void notEqualForDifferentSubjects(String first, String second) {
            assertNotEquals(new JwtPrincipal(claims(first, false)), new JwtPrincipal(claims(second, false)));
        }

        @Test
        @DisplayName("reflexive")
        void isReflexive() {
            JwtPrincipal principal = new JwtPrincipal(claims("alice", false));

            assertEquals(principal, principal);
        }

        @Test
        @DisplayName("not equal to null")
        void notEqualToNull() {
            assertFalse(new JwtPrincipal(claims("alice", false)).equals(null));
        }

        @Test
        @DisplayName("not equal to another Principal implementation reporting the same name")
        void notEqualToForeignPrincipalWithSameName() {
            Principal other = () -> "alice";

            assertFalse(new JwtPrincipal(claims("alice", false)).equals(other));
        }

        @Test
        @DisplayName("not equal to a subclass instance with the same name")
        void notEqualToSubclassInstance() {
            JwtPrincipal base = new JwtPrincipal(claims("alice", false));
            JwtPrincipal subclass = new JwtPrincipal(claims("alice", false)) {
            };

            assertFalse(base.equals(subclass));
            assertFalse(subclass.equals(base));
        }

        @Test
        @DisplayName("equal principals have the same hashCode")
        void hashCodeMatchesForEqualInstances() {
            assertEquals(new JwtPrincipal(claims("alice", false)).hashCode(),
                    new JwtPrincipal(claims("alice", true)).hashCode());
        }

        @Test
        @DisplayName("different subjects produce different hashCodes")
        void hashCodeDiffersForDifferentSubjects() {
            assertNotEquals(new JwtPrincipal(claims("alice", false)).hashCode(),
                    new JwtPrincipal(claims("bob", false)).hashCode());
        }

        @Test
        @DisplayName("unnamed principals share the hashCode derived from a null name")
        void unnamedHashCodeIsStable() {
            JwtPrincipal first = new JwtPrincipal(new JwtClaims(new HashMap<>()));
            JwtPrincipal second = new JwtPrincipal(new JwtClaims(new HashMap<>()));

            assertEquals(first.hashCode(), second.hashCode());
            assertEquals(Objects.hash(new Object[]{null}), first.hashCode());
        }

        @Test
        @DisplayName("an unnamed principal is still equal to itself through the identity fast path")
        void unnamedPrincipalIsIdenticalToItself() {
            JwtPrincipal principal = new JwtPrincipal(new JwtClaims(new HashMap<>()));

            assertSame(principal, principal);
            assertTrue(principal.equals(principal));
        }

        @Test
        @DisplayName("SUSPECTED BUG: comparing two unnamed principals throws NullPointerException "
                + "instead of reporting them equal")
        void unnamedPrincipalsCannotBeCompared() {
            JwtPrincipal first = new JwtPrincipal(new JwtClaims(new HashMap<>()));
            JwtPrincipal second = new JwtPrincipal(new JwtClaims(new HashMap<>()));

            NullPointerException thrown = assertThrows(NullPointerException.class, () -> first.equals(second));
            assertTrue(thrown.getMessage().contains("JwtPrincipal.getName()"), thrown.getMessage());
        }

        @Test
        @DisplayName("a named principal compared with an unnamed one reports false")
        void namedAgainstUnnamedReportsFalse() {
            JwtPrincipal named = new JwtPrincipal(claims("alice", false));
            JwtPrincipal unnamed = new JwtPrincipal(new JwtClaims(new HashMap<>()));

            assertFalse(named.equals(unnamed));
        }

        @Test
        @DisplayName("SUSPECTED BUG: an unnamed principal compared with a named one throws "
                + "NullPointerException instead of returning false")
        void unnamedAgainstNamedThrowsNpe() {
            JwtPrincipal named = new JwtPrincipal(claims("alice", false));
            JwtPrincipal unnamed = new JwtPrincipal(new JwtClaims(new HashMap<>()));

            assertThrows(NullPointerException.class, () -> unnamed.equals(named));
        }
    }

    @Nested
    @DisplayName("#toString()")
    class StringRepresentation {

        @ParameterizedTest(name = "subject [{0}] -> [{1}]")
        @CsvSource(delimiter = '|', value = {
                "alice|JwtPrincipal {name='alice'}",
                "''|JwtPrincipal {name=''}",
                "irakeshk|JwtPrincipal {name='irakeshk'}"
        })
        void rendersTheSubject(String subject, String expected) {
            assertEquals(expected, new JwtPrincipal(claims(subject, false)).toString());
        }

        @Test
        @DisplayName("an unnamed principal renders name='null'")
        void rendersNullSubjectLiterally() {
            assertEquals("JwtPrincipal {name='null'}", new JwtPrincipal(new JwtClaims(new HashMap<>())).toString());
        }
    }

    private static JwtClaims claims(String subject, boolean expired) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", subject);
        JwtClaims jwtClaims = new JwtClaims(claims);
        jwtClaims.setExpired(expired);
        return jwtClaims;
    }
}
