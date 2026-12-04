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

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link OAuthAccessToken}.
 *
 * <p>This is the object an {@code OAuthAccessTokenConsumer} receives after the code exchange, so
 * every field has to survive the copy out of the scribejava token untouched.</p>
 */
@DisplayName("OAuthAccessToken")
class OAuthAccessTokenTest {

    private static final String ACCESS_TOKEN = "gho_16C7e42F292c6912E7710c838347Ae178B4a";

    private static final String REFRESH_TOKEN = "ghr_1B4a2e77838347a7E79BcE9d4537Ed131F47";

    private OAuthAccessToken token(String type, Integer expiresIn, String refresh, String scope) {
        return new OAuthAccessToken(ACCESS_TOKEN, type, expiresIn, refresh, scope);
    }

    @Nested
    @DisplayName("#OAuthAccessToken(String, String, Integer, String, String)")
    class Construction {

        @Test
        @DisplayName("every field is kept exactly as given")
        void keepsEveryValue() {
            OAuthAccessToken accessToken = new OAuthAccessToken(ACCESS_TOKEN, "bearer", 3600,
                    REFRESH_TOKEN, "read:user user:email");
            assertEquals(ACCESS_TOKEN, accessToken.getAccessToken());
            assertEquals("bearer", accessToken.getTokenType());
            assertEquals(3600, accessToken.getExpiresIn().intValue());
            assertEquals(REFRESH_TOKEN, accessToken.getRefreshToken());
            assertEquals("read:user user:email", accessToken.getScope());
        }

        @Test
        @DisplayName("the very same String instances are kept, nothing is copied or normalised")
        void keepsTheInstances() {
            String access = new String(ACCESS_TOKEN);
            String scope = new String("repo");
            OAuthAccessToken accessToken = new OAuthAccessToken(access, "bearer", 1, null, scope);
            assertSame(access, accessToken.getAccessToken());
            assertSame(scope, accessToken.getScope());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "Bearer", "MAC", "mac", "unknown-scheme"})
        @DisplayName("the token type is not validated against the OAuth registry")
        void tokenTypeIsNotValidated(String tokenType) {
            assertEquals(tokenType, token(tokenType, 0, null, null).getTokenType());
        }

        @ParameterizedTest(name = "expiresIn {0}")
        @CsvSource({"0", "-1", "1", "3600", "2147483647", "-2147483648"})
        @DisplayName("the expiry is not validated: a zero or negative lifetime is accepted verbatim")
        void expiresInIsNotValidated(int expiresIn) {
            assertEquals(expiresIn, token("bearer", expiresIn, null, null).getExpiresIn().intValue());
        }

        @Test
        @DisplayName("a missing expiry stays null, no default is invented")
        void expiryMayBeNull() {
            assertNull(token("bearer", null, null, null).getExpiresIn());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null access token is accepted, the object cannot be trusted to be usable")
        void accessTokenMayBeNull() {
            assertNull(new OAuthAccessToken(null, "bearer", 60, null, null).getAccessToken());
        }

        @Test
        @DisplayName("toString is the inherited Object one, so logging the token prints no secret")
        void toStringHasNoSecret() {
            OAuthAccessToken accessToken = token("bearer", 60, REFRESH_TOKEN, "repo");
            String printed = accessToken.toString();
            assertTrue(printed.startsWith("com.adeptj.modules.security.oauth.OAuthAccessToken@"), printed);
            assertFalse(printed.contains(ACCESS_TOKEN));
            assertFalse(printed.contains(REFRESH_TOKEN));
        }
    }

    @Nested
    @DisplayName("immutability")
    class Immutability {

        @Test
        @DisplayName("there are no setters, the token can only be created through the constructor")
        void hasNoSetters() {
            Set<String> methods = Arrays.stream(OAuthAccessToken.class.getDeclaredMethods())
                    .map(Method::getName)
                    .collect(Collectors.toSet());
            assertEquals(Set.of("getAccessToken", "getTokenType", "getExpiresIn", "getRefreshToken",
                    "getScope"), methods);
        }

        @Test
        @DisplayName("all five values are held in private fields, so only the constructor can set them")
        void fieldsArePrivate() {
            java.lang.reflect.Field[] fields = OAuthAccessToken.class.getDeclaredFields();
            assertEquals(5, fields.length);
            for (java.lang.reflect.Field field : fields) {
                assertTrue(java.lang.reflect.Modifier.isPrivate(field.getModifiers()), field.getName());
            }
        }
    }

    @Nested
    @DisplayName("equality")
    class Equality {

        @Test
        @DisplayName("SUSPECTED BUG: equality is identity, two identical tokens are not equal")
        void identityOnly() {
            OAuthAccessToken first = token("bearer", 60, REFRESH_TOKEN, "repo");
            OAuthAccessToken second = token("bearer", 60, REFRESH_TOKEN, "repo");
            assertEquals(first.getAccessToken(), second.getAccessToken());
            assertNotEquals(first, second);
        }

        @Test
        @DisplayName("an instance is equal to itself, so HashMap lookups work per instance")
        void reflexive() {
            OAuthAccessToken accessToken = token("bearer", 60, null, null);
            assertEquals(accessToken, accessToken);
            assertSame(accessToken, accessToken);
        }
    }
}
