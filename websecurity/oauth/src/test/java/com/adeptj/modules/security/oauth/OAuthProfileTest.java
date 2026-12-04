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

package com.adeptj.modules.security.oauth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link OAuthProfile}.
 *
 * <p>A profile is the bag an {@code OAuthAccessTokenConsumer} builds from the IdP response. Because
 * it extends {@code HashMap<String, String>} and only overrides {@code equals} with a call to
 * {@code super}, the three typed identity fields are invisible to equality - which the tests below
 * assert as the real behaviour.</p>
 */
@DisplayName("OAuthProfile")
class OAuthProfileTest {

    private OAuthProfile profile(String first, String last, String email) {
        OAuthProfile profile = new OAuthProfile();
        profile.setFirstName(first);
        profile.setLastName(last);
        profile.setEmail(email);
        return profile;
    }

    @Nested
    @DisplayName("#setFirstName/#getFirstName")
    class FirstName {

        @Test
        @DisplayName("is null until it is set")
        void defaultsToNull() {
            assertNull(new OAuthProfile().getFirstName());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"Ada", "  Ada ", "ada"})
        void valueIsStoredVerbatim(String first) {
            OAuthProfile profile = new OAuthProfile();
            profile.setFirstName(first);
            assertEquals(first, profile.getFirstName());
        }

        @Test
        @DisplayName("the last write wins")
        void lastWriteWins() {
            OAuthProfile profile = new OAuthProfile();
            profile.setFirstName("Grace");
            profile.setFirstName("Ada");
            assertEquals("Ada", profile.getFirstName());
        }
    }

    @Nested
    @DisplayName("#setLastName/#getLastName and #setEmail/#getEmail")
    class LastNameAndEmail {

        @ParameterizedTest(name = "last=\"{0}\" email=\"{1}\"")
        @CsvSource(delimiter = '|', value = {
                "Lovelace|ada@example.com",
                "||",
                " | ",
                "Curie|marie@physique.fr"
        })
        void bothAreStoredVerbatim(String last, String email) {
            OAuthProfile profile = profile("Marie", last, email);
            assertEquals(last, profile.getLastName());
            assertEquals(email, profile.getEmail());
        }

        @Test
        @DisplayName("SUSPECTED BUG: the email is not normalised, so Ada's identity can be written many ways")
        void emailIsNotNormalised() {
            OAuthProfile profile = profile("Ada", "L", "  ADA@Example.COM ");
            assertEquals("  ADA@Example.COM ", profile.getEmail());
        }
    }

    @Nested
    @DisplayName("#addAttribute(String, String)")
    class AddAttribute {

        @Test
        @DisplayName("is a plain map put")
        void putsIntoTheMap() {
            OAuthProfile profile = new OAuthProfile();
            profile.addAttribute("id", "4711");
            assertEquals("4711", profile.get("id"));
            assertEquals(1, profile.size());
            assertTrue(profile.containsKey("id"));
        }

        @Test
        @DisplayName("repeated calls accumulate, an existing key is overwritten")
        void accumulatesAndOverwrites() {
            OAuthProfile profile = new OAuthProfile();
            profile.addAttribute("login", "ada");
            profile.addAttribute("avatar", "https://example.com/a.png");
            profile.addAttribute("login", "ada-lovelace");
            assertEquals(2, profile.size());
            assertEquals("ada-lovelace", profile.get("login"));
        }

        @ParameterizedTest(name = "addAttribute(\"{0}\", \"{1}\")")
        @CsvSource(delimiter = '|', value = {
                "key|",
                "|value",
                "||",
                "weird key|weird value"
        })
        void nullsAndOdditiesAreAccepted(String key, String value) {
            OAuthProfile profile = new OAuthProfile();
            profile.addAttribute(key, value);
            assertEquals(1, profile.size());
            assertEquals(value, profile.get(key));
        }

        @Test
        @DisplayName("the typed fields are not part of the map, addAttribute cannot reach them")
        void typedFieldsAreSeparateFromTheMap() {
            OAuthProfile profile = profile("Ada", "Lovelace", "ada@example.com");
            profile.addAttribute("firstName", "different");
            assertEquals("different", profile.get("firstName"));
            assertEquals("Ada", profile.getFirstName());
        }

        @Test
        @DisplayName("values are read back through the Map contract as well")
        void mapContractWorks() {
            OAuthProfile profile = new OAuthProfile();
            profile.addAttribute("a", "1");
            profile.addAttribute("b", "2");
            Map<String, String> copy = new HashMap<>(profile);
            assertEquals(profile, copy);
            assertEquals(2, profile.keySet().size());
            profile.remove("a");
            assertFalse(profile.containsKey("a"));
        }
    }

    @Nested
    @DisplayName("#equals(Object)")
    class Equality {

        @Test
        @DisplayName("SUSPECTED BUG: identity fields are ignored, two different people can be equal")
        void identityFieldsAreIgnored() {
            OAuthProfile ada = profile("Ada", "Lovelace", "ada@example.com");
            OAuthProfile grace = profile("Grace", "Hopper", "grace@example.net");
            ada.addAttribute("id", "1");
            grace.addAttribute("id", "1");
            assertEquals(ada, grace);
            assertEquals(ada.hashCode(), grace.hashCode());
        }

        @Test
        @DisplayName("the map content decides: a different attribute makes two profiles different")
        void mapContentDecides() {
            OAuthProfile first = profile("Ada", "L", "a@b.c");
            OAuthProfile second = profile("Ada", "L", "a@b.c");
            first.addAttribute("id", "1");
            assertNotEquals(first, second);
            second.addAttribute("id", "1");
            assertEquals(first, second);
        }

        @Test
        @DisplayName("a profile equals a bare HashMap with the same entries")
        void equalsAForeignMap() {
            OAuthProfile profile = new OAuthProfile();
            profile.addAttribute("id", "42");
            Map<String, String> plain = new HashMap<>();
            plain.put("id", "42");
            assertTrue(profile.equals(plain));
            assertTrue(plain.equals(profile));
        }

        @Test
        @DisplayName("an empty profile equals another empty profile, whatever its identity fields")
        void emptyProfilesAreEqual() {
            assertEquals(profile("A", "B", "a@b.c"), profile("X", "Y", "x@y.z"));
        }

        @Test
        @DisplayName("null and a foreign type are not equal")
        void rejectsNullAndForeignTypes() {
            assertFalse(new OAuthProfile().equals(null));
            assertFalse(new OAuthProfile().equals("id"));
        }

        @Test
        @DisplayName("equals is overridden but hashCode is not, so both still only look at the entries")
        void overrideIsADelegation() throws NoSuchMethodException {
            assertEquals(OAuthProfile.class,
                    OAuthProfile.class.getDeclaredMethod("equals", Object.class).getDeclaringClass());
            assertFalse(Arrays.stream(OAuthProfile.class.getDeclaredMethods())
                    .anyMatch(method -> "hashCode".equals(method.getName())),
                    "hashCode must stay the inherited one, only equals is overridden");
        }
    }

    @Nested
    @DisplayName("type contract")
    class TypeContract {

        @Test
        @DisplayName("is a Serializable HashMap, so a profile can end up in a session or a cache")
        void isASerializableHashMap() {
            assertTrue(HashMap.class.isAssignableFrom(OAuthProfile.class));
            assertTrue(Serializable.class.isAssignableFrom(OAuthProfile.class));
            assertEquals(HashMap.class, OAuthProfile.class.getSuperclass());
        }

        @Test
        @DisplayName("declares exactly the three accessors, addAttribute and the equals override")
        void declaredMethods() {
            Set<String> declared = Arrays.stream(OAuthProfile.class.getDeclaredMethods())
                    .map(Method::getName)
                    .collect(Collectors.toSet());
            assertEquals(Set.of("getFirstName", "setFirstName", "getLastName", "setLastName",
                    "getEmail", "setEmail", "addAttribute", "equals"), declared);
        }
    }
}
