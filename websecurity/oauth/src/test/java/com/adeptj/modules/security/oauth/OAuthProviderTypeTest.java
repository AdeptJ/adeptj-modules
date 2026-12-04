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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link OAuthProviderType}.
 *
 * <p>{@code from(String)} is the gatekeeper of the whole OAuth configuration: {@code OAuthProviderImpl}
 * turns a {@code null} result into {@code IllegalArgumentException("Unknown provider(..)")}. The lookup
 * is case sensitive, which is exactly what an operator typing {@code GitHub} into the WebConsole will
 * hit.</p>
 */
@DisplayName("OAuthProviderType")
class OAuthProviderTypeTest {

    @Nested
    @DisplayName("#toString()")
    class ToText {

        @ParameterizedTest(name = "{0}.toString() = \"{1}\"")
        @CsvSource(delimiter = '|', value = {
                "GITHUB|github",
                "GOOGLE|google",
                "FACEBOOK|facebook",
                "LINKEDIN|linkedin"
        })
        void theTextFormIsTheLowerCasedProviderName(OAuthProviderType type, String expected) {
            assertEquals(expected, type.toString());
        }

        @Test
        @DisplayName("the text form is the lower case constant name, so the two are never interchangeable")
        void textFormIsNotTheEnumName() {
            for (OAuthProviderType type : OAuthProviderType.values()) {
                assertEquals(type.name().toLowerCase(Locale.ROOT), type.toString(), type.name());
                assertNotEquals(type.name(), type.toString(), type.name());
            }
        }
    }

    @Nested
    @DisplayName("#from(String)")
    class From {

        @ParameterizedTest(name = "from(\"{0}\") -> {1}")
        @CsvSource(delimiter = '|', value = {
                "github|GITHUB",
                "google|GOOGLE",
                "facebook|FACEBOOK",
                "linkedin|LINKEDIN"
        })
        void resolvesEveryKnownProvider(String providerName, OAuthProviderType expected) {
            assertSame(expected, OAuthProviderType.from(providerName));
        }

        @ParameterizedTest(name = "from(\"{0}\") -> null")
        @ValueSource(strings = {"GitHub", "GITHub", "Github", "GOOGLE", " github", "github ", "git hub",
                "git", "gitlab", "bitbucket", "microsoft", "okta", "openid"})
        @DisplayName("SUSPECTED BUG: the match is case and whitespace strict, so a typo is \"unknown provider\"")
        void unknownProviderNamesYieldNull(String providerName) {
            assertNull(OAuthProviderType.from(providerName));
        }

        @ParameterizedTest
        @NullAndEmptySource
        void nullAndEmptyYieldNull(String providerName) {
            assertNull(OAuthProviderType.from(providerName));
        }

        @Test
        @DisplayName("every provider resolves through its own text form")
        void everyProviderRoundTrips() {
            for (OAuthProviderType type : OAuthProviderType.values()) {
                assertSame(type, OAuthProviderType.from(type.toString()));
            }
        }

        @Test
        @DisplayName("the lookup is a linear scan, no map, so the order of the constants cannot matter")
        void lookupIsIndependentOfDeclarationOrder() {
            assertSame(OAuthProviderType.LINKEDIN, OAuthProviderType.from("linkedin"));
            assertSame(OAuthProviderType.GITHUB, OAuthProviderType.from("github"));
        }
    }

    @Nested
    @DisplayName("enum contract")
    class EnumContract {

        @Test
        @DisplayName("exactly four providers are supported")
        void fourProviders() {
            assertEquals(4, OAuthProviderType.values().length);
        }

        @ParameterizedTest(name = "{0} survives valueOf")
        @EnumSource(OAuthProviderType.class)
        void valueOfUsesTheConstantName(OAuthProviderType type) {
            assertSame(type, OAuthProviderType.valueOf(type.name()));
        }

        @Test
        @DisplayName("valueOf does not accept the text form")
        void valueOfRejectsTheTextForm() {
            assertThrows(IllegalArgumentException.class, () -> OAuthProviderType.valueOf("github"));
        }

        @Test
        @DisplayName("values() returns a fresh array every call, callers cannot corrupt the enum")
        void valuesIsACopy() {
            OAuthProviderType[] first = OAuthProviderType.values();
            first[0] = null;
            assertSame(OAuthProviderType.GITHUB, OAuthProviderType.values()[0]);
        }
    }
}
