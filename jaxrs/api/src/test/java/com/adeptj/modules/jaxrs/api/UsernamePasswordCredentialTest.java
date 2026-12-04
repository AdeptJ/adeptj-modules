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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link UsernamePasswordCredential}.
 */
@DisplayName("UsernamePasswordCredential")
class UsernamePasswordCredentialTest {

    private final UsernamePasswordCredential credential = new UsernamePasswordCredential("alice", "s3cr3t");

    @Nested
    @DisplayName("#UsernamePasswordCredential(String, String)")
    class Construction {

        @Test
        @DisplayName("keeps the username and exposes the password as chars")
        void keepsBothValues() {
            assertEquals("alice", credential.getUsername());
            assertArrayEquals("s3cr3t".toCharArray(), credential.getPassword());
        }

        @ParameterizedTest(name = "password [{0}] is converted char by char")
        @CsvSource({"s3cr3t", "' '", "pässwörd", "'a,b'"})
        void passwordIsConvertedToChars(String password) {
            assertEquals(password.length(), new UsernamePasswordCredential("u", password).getPassword().length);
        }

        @Test
        @DisplayName("an empty password yields a zero length char array")
        void emptyPasswordYieldsEmptyArray() {
            char[] password = new UsernamePasswordCredential("alice", "").getPassword();

            assertEquals(0, password.length);
        }

        @Test
        @DisplayName("despite the @NotNull annotations a null username is accepted at construction")
        void nullUsernameIsNotChecked() {
            UsernamePasswordCredential own = new UsernamePasswordCredential(null, "x");

            assertNull(own.getUsername());
            assertArrayEquals("x".toCharArray(), own.getPassword());
        }

        @Test
        @DisplayName("a null password throws NullPointerException from toCharArray()")
        void nullPasswordThrowsNpe() {
            assertThrows(NullPointerException.class, () -> new UsernamePasswordCredential("alice", null));
        }
    }

    @Nested
    @DisplayName("#getPassword()")
    class GetPassword {

        @Test
        @DisplayName("hands out the internal array, not a copy")
        void handsOutInternalArray() {
            assertSame(credential.getPassword(), credential.getPassword());
        }

        @Test
        @DisplayName("mutating the returned array mutates the credential (callers must be trusted)")
        void returnedArrayIsLive() {
            credential.getPassword()[0] = 'X';

            assertEquals('X', credential.getPassword()[0]);
        }
    }

    @Nested
    @DisplayName("#clear()")
    class Clear {

        @Test
        @DisplayName("overwrites the original password array with Character.MIN_VALUE")
        void zeroesTheOriginalArray() {
            char[] original = credential.getPassword();

            credential.clear();

            char[] wiped = new char[original.length];
            Arrays.fill(wiped, Character.MIN_VALUE);
            assertArrayEquals(wiped, original);
        }

        @Test
        @DisplayName("replaces the password with a shared zero length array")
        void swapsInSharedEmptyArray() {
            credential.clear();

            assertSame(EMPTY_SENTINEL(), credential.getPassword());
            assertEquals(0, credential.getPassword().length);
        }

        @Test
        @DisplayName("every cleared credential shares the very same empty array")
        void emptyArrayIsSharedAcrossInstances() {
            UsernamePasswordCredential first = new UsernamePasswordCredential("a", "one");
            UsernamePasswordCredential second = new UsernamePasswordCredential("b", "two");

            first.clear();
            second.clear();

            assertSame(first.getPassword(), second.getPassword());
        }

        @Test
        @DisplayName("clearing twice is a no-op and does not blow up")
        void isIdempotent() {
            credential.clear();

            credential.clear();

            assertSame(EMPTY_SENTINEL(), credential.getPassword());
        }

        @Test
        @DisplayName("clearing a credential whose password was already empty short circuits")
        void clearingEmptyPasswordIsANoOp() {
            UsernamePasswordCredential own = new UsernamePasswordCredential("alice", "");
            own.clear();
            own.addRoles("admin");

            assertSame(EMPTY_SENTINEL(), own.getPassword());
            assertEquals(Set.of("admin"), own.getRoles());
        }

        @Test
        @DisplayName("clearing does not touch the username")
        void usernameSurvives() {
            credential.clear();

            assertEquals("alice", credential.getUsername());
        }
    }

    @Nested
    @DisplayName("#addRoles(String...)")
    class AddRoles {

        @Test
        @DisplayName("collects the varargs into a Set")
        void collectsVarargs() {
            credential.addRoles("admin", "developer");

            assertEquals(Set.of("admin", "developer"), credential.getRoles());
        }

        @Test
        @DisplayName("duplicate roles collapse into one entry")
        void duplicatesCollapse() {
            credential.addRoles("admin", "admin", "admin");

            assertEquals(1, credential.getRoles().size());
        }

        @Test
        @DisplayName("the result is a mutable HashSet")
        void resultIsMutableHashSet() {
            credential.addRoles("admin");

            assertTrue(credential.getRoles() instanceof HashSet);
            credential.getRoles().add("developer");
            assertEquals(2, credential.getRoles().size());
        }

        @Test
        @DisplayName("a null array leaves roles null")
        void nullArrayLeavesRolesNull() {
            credential.addRoles((String[]) null);

            assertNull(credential.getRoles());
        }

        @Test
        @DisplayName("an empty varargs array leaves roles null instead of creating an empty Set")
        void emptyVarargsLeaveRolesNull() {
            credential.addRoles();

            assertNull(credential.getRoles());
        }

        @Test
        @DisplayName("a single null element is kept as a null entry")
        void nullElementIsKept() {
            credential.addRoles((String) null);

            assertEquals(1, credential.getRoles().size());
            assertTrue(credential.getRoles().contains(null));
        }

        @Test
        @DisplayName("a second call replaces, it does not accumulate")
        void secondCallReplaces() {
            credential.addRoles("admin");

            credential.addRoles("manager", "auditor");

            assertEquals(Set.of("manager", "auditor"), credential.getRoles());
        }

        @ParameterizedTest(name = "role [{0}] is stored verbatim")
        @ValueSource(strings = {"admin", " ", "ROLE_ADMIN", "cn=admins,ou=roles"})
        void rolesAreStoredVerbatim(String role) {
            credential.addRoles(role);

            assertTrue(credential.getRoles().contains(role));
        }
    }

    @Nested
    @DisplayName("#setRoles(Set) / #getRoles()")
    class SetRoles {

        @Test
        @DisplayName("stores the given Set instance without copying")
        void storesGivenInstance() {
            Set<String> roles = new LinkedHashSet<>(List.of("admin"));

            credential.setRoles(roles);

            assertSame(roles, credential.getRoles());
        }

        @Test
        @DisplayName("null clears the roles")
        void nullClearsRoles() {
            credential.setRoles(Set.of("admin"));

            credential.setRoles(null);

            assertNull(credential.getRoles());
        }

        @Test
        @DisplayName("an empty Set is stored as-is, unlike addRoles")
        void emptySetIsStoredAsIs() {
            credential.setRoles(Set.of());

            assertEquals(0, credential.getRoles().size());
        }

        @Test
        @DisplayName("roles are null until somebody sets them")
        void rolesStartOutNull() {
            assertNull(credential.getRoles());
        }
    }

    @Nested
    @DisplayName("#equals(Object) / #hashCode()")
    class Equality {

        @Test
        @DisplayName("equal for the same username even with a different password")
        void usernameOnlyEquality() {
            assertEquals(credential, new UsernamePasswordCredential("alice", "totally-different"));
        }

        @Test
        @DisplayName("roles are not part of equality either")
        void rolesAreNotPartOfEquality() {
            UsernamePasswordCredential other = new UsernamePasswordCredential("alice", "s3cr3t");
            other.addRoles("admin");

            assertEquals(credential, other);
            assertEquals(credential.hashCode(), other.hashCode());
        }

        @Test
        @DisplayName("not equal for a different username")
        void notEqualForOtherUsername() {
            assertNotEquals(credential, new UsernamePasswordCredential("bob", "s3cr3t"));
        }

        @ParameterizedTest(name = "[{0}] is not [{1}]")
        @CsvSource({"alice, bob", "alice, Alice", "'', alice", "'', ' '"})
        @DisplayName("never equal when the usernames differ")
        void notEqualForEveryDifferentUsername(String first, String second) {
            UsernamePasswordCredential own = new UsernamePasswordCredential(first, "s3cr3t");

            assertNotEquals(own, new UsernamePasswordCredential(second, "s3cr3t"));
        }

        @Test
        @DisplayName("reflexive")
        void isReflexive() {
            assertEquals(credential, credential);
        }

        @Test
        @DisplayName("not equal to null")
        void notEqualToNull() {
            assertFalse(credential.equals(null));
        }

        @Test
        @DisplayName("not equal to a foreign type")
        void notEqualToForeignType() {
            assertFalse(credential.equals("alice"));
        }

        @Test
        @DisplayName("equal instances hash the same, and the hash is the username hash")
        void hashCodeIsUsernameOnly() {
            assertEquals(Objects.hash("alice"), credential.hashCode());
            assertEquals(credential.hashCode(), new UsernamePasswordCredential("alice", "x").hashCode());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a credential built with a null username throws NPE on equals")
        void nullUsernameBreaksEquals() {
            UsernamePasswordCredential unnamed = new UsernamePasswordCredential(null, "x");

            assertThrows(NullPointerException.class, () -> unnamed.equals(credential));
            // the very same comparison from the other side is merely false
            assertFalse(credential.equals(unnamed));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null username still hashes fine, so hashing and equals disagree")
        void nullUsernameHashesButCannotCompare() {
            UsernamePasswordCredential unnamed = new UsernamePasswordCredential(null, "x");

            assertEquals(Objects.hash((String) null), unnamed.hashCode());
            assertThrows(NullPointerException.class,
                    () -> unnamed.equals(new UsernamePasswordCredential(null, "x")));
        }
    }

    @Nested
    @DisplayName("password hygiene")
    class PasswordHygiene {

        @Test
        @DisplayName("the password String itself is never retained, only its char copy")
        void noPasswordStringRetained() {
            assertEquals(0L, Arrays.stream(UsernamePasswordCredential.class.getDeclaredFields())
                    .filter(field -> field.getType() == String.class && "password".equals(field.getName()))
                    .count());
        }

        @Test
        @DisplayName("two credentials built from the same password do not share their arrays")
        void arraysAreNotSharedBetweenInstances() {
            UsernamePasswordCredential first = new UsernamePasswordCredential("a", "same");
            UsernamePasswordCredential second = new UsernamePasswordCredential("b", "same");

            assertNotSame(first.getPassword(), second.getPassword());

            first.clear();
            assertArrayEquals("same".toCharArray(), second.getPassword());
        }
    }

    /**
     * The zero length array the implementation swaps in on {@code clear()}.
     */
    private static char[] EMPTY_SENTINEL() {
        try {
            java.lang.reflect.Field field = UsernamePasswordCredential.class.getDeclaredField("EMPTY_CHAR_ARRAY");
            field.setAccessible(true);
            return (char[]) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
