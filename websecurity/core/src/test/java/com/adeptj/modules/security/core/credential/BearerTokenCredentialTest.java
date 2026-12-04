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

package com.adeptj.modules.security.core.credential;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

import static com.adeptj.modules.security.core.SecurityConstants.HEADER_AUTHORIZATION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link BearerTokenCredential}.
 *
 * <p>The whole extraction is a {@code startsWith("Bearer")} check followed by
 * {@code StringUtils.substring(header, 7)}, so the tests below pin down exactly what the seven
 * character offset does to odd but perfectly legal {@code Authorization} headers.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BearerTokenCredential")
class BearerTokenCredentialTest {

    private static final String JWT = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJhZG1pbiJ9.signature";

    @Mock
    private HttpServletRequest request;

    private void authorization(String value) {
        when(request.getHeader(HEADER_AUTHORIZATION)).thenReturn(value);
    }

    @Nested
    @DisplayName("#from(HttpServletRequest)")
    class From {

        @ParameterizedTest(name = "\"{0}\" yields the token after the 7 character prefix")
        @CsvSource(delimiter = '|', value = {
                "Bearer eyJhbGciOiJIUzI1NiJ9.payload.signature|eyJhbGciOiJIUzI1NiJ9.payload.signature",
                "Bearer opaque-token-3735928559|opaque-token-3735928559",
                "Bearer a|a",
                "Bearer abcdefghij klm|abcdefghij klm"
        })
        void extractsEverythingAfterTheSevenCharacterPrefix(String header, String expectedToken) {
            authorization(header);
            Credential credential = BearerTokenCredential.from(request);
            assertInstanceOf(BearerTokenCredential.class, credential);
            assertEquals(expectedToken, ((BearerTokenCredential) credential).getToken());
        }

        @ParameterizedTest(name = "Authorization: \"{0}\" is not a bearer credential")
        @NullAndEmptySource
        @ValueSource(strings = {
                "Basic dXNlcjpzZWNyZXQ=",
                "Digest username=\"admin\"",
                "bearer " + JWT,
                "BEARER " + JWT,
                "BeArEr " + JWT,
                " X-Token abc"
        })
        @DisplayName("only the exact case sensitive \"Bearer\" prefix is accepted")
        void rejectsAnythingThatDoesNotStartWithTheExactScheme(String header) {
            authorization(header);
            assertNull(BearerTokenCredential.from(request));
        }

        @Test
        @DisplayName("the token is taken verbatim, no trimming and no decoding")
        void doesNotTrimOrDecode() {
            authorization("Bearer   spaced-out-token  ");
            Credential credential = BearerTokenCredential.from(request);
            assertInstanceOf(BearerTokenCredential.class, credential);
            assertEquals("  spaced-out-token  ", ((BearerTokenCredential) credential).getToken());
        }

        @Test
        @DisplayName("SUSPECTED BUG: \"Bearer\" with no space at all yields a credential with an empty token")
        void headerShorterThanThePrefixYieldsAnEmptyToken() {
            authorization("Bearer");
            Credential credential = BearerTokenCredential.from(request);
            assertInstanceOf(BearerTokenCredential.class, credential);
            assertEquals("", ((BearerTokenCredential) credential).getToken());
            assertNotNull(credential);
        }

        @ParameterizedTest(name = "\"{0}\" is accepted and the token becomes \"{1}\"")
        @CsvSource(delimiter = '|', value = {
                "BearerXeyJ.abc.sig|eyJ.abc.sig",
                "BearerTokeneyJ.abc.sig|okeneyJ.abc.sig",
                "Bearerly-token|y-token"
        })
        @DisplayName("SUSPECTED BUG: a scheme that merely starts with \"Bearer\" is treated as bearer")
        void anySchemeStartingWithBearerIsAccepted(String header, String expectedToken) {
            // TOKEN_START_POS is a fixed offset: the character at index 6 is never checked to be a
            // space and the scheme is never compared as a word, so anything that starts with
            // "Bearer" produces a credential and everything from index 7 becomes the token.
            authorization(header);
            Credential credential = BearerTokenCredential.from(request);
            assertInstanceOf(BearerTokenCredential.class, credential);
            assertEquals(expectedToken, ((BearerTokenCredential) credential).getToken());
        }

        @Test
        @DisplayName("the Authorization header is the only thing that is looked at")
        void looksAtNothingButTheAuthorizationHeader() {
            authorization(null);
            assertNull(BearerTokenCredential.from(request));
            // no getMethod()/getRequestURI()/getParameter() call, so a POST login form is not
            // inspected here at all.
        }
    }

    @Nested
    @DisplayName("#getToken()")
    class GetToken {

        @Test
        @DisplayName("returns the value handed to the factory, unchanged and on every call")
        void returnsTheSameInstance() {
            authorization("Bearer " + JWT);
            BearerTokenCredential credential =
                    (BearerTokenCredential) BearerTokenCredential.from(request);
            assertSame(credential.getToken(), credential.getToken());
            assertEquals(JWT, credential.getToken());
        }

        @Test
        @DisplayName("is not a String constant: two identical tokens are two different instances")
        void tokenIsNotInterned() {
            authorization("Bearer " + JWT);
            BearerTokenCredential first = (BearerTokenCredential) BearerTokenCredential.from(request);
            authorization("Bearer " + JWT);
            BearerTokenCredential second = (BearerTokenCredential) BearerTokenCredential.from(request);
            assertEquals(first.getToken(), second.getToken());
            assertNotSame(first.getToken(), second.getToken());
        }
    }

    @Nested
    @DisplayName("#clear()")
    class Clear {

        @Test
        @DisplayName("is the inherited no-op default: a bearer token is not wiped after use")
        void isANoOp() {
            authorization("Bearer " + JWT);
            Credential credential = BearerTokenCredential.from(request);
            credential.clear();
            assertEquals(JWT, ((BearerTokenCredential) credential).getToken());
        }
    }

    @Test
    @DisplayName("the only constructor is private, instances come from #from(HttpServletRequest)")
    void constructorIsPrivate() {
        Constructor<?>[] constructors = BearerTokenCredential.class.getDeclaredConstructors();
        assertEquals(1, constructors.length);
        assertTrue(Modifier.isPrivate(constructors[0].getModifiers()));
        assertEquals(1, constructors[0].getParameterCount());
    }
}
