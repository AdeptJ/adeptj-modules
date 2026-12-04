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
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.adeptj.modules.security.core.SecurityConstants.LOGIN_URI_SUFFIX;
import static com.adeptj.modules.security.core.SecurityConstants.PARAM_J_PASSWORD;
import static com.adeptj.modules.security.core.SecurityConstants.PARAM_J_USERNAME;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link UsernamePasswordCredential}.
 *
 * <p>A credential is only minted when all three conditions of {@code from()} hold: the POST method,
 * both parameters present and non empty, and a request URI ending in {@code osgi_j_security_check}.
 * The decision matrix below walks through each combination.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UsernamePasswordCredential")
class UsernamePasswordCredentialTest {

    private static final String LOGIN_URI = "/admin/" + LOGIN_URI_SUFFIX;

    private static final String USERNAME = "admin";

    private static final String PASSWORD = "Adm1n!Secret";

    @Mock
    private HttpServletRequest request;

    private void loginForm(String method, String uri, String username, String password) {
        when(request.getParameter(PARAM_J_USERNAME)).thenReturn(username);
        when(request.getParameter(PARAM_J_PASSWORD)).thenReturn(password);
        when(request.getMethod()).thenReturn(method);
        // getRequestURI() is only reached once the method and both parameters passed their checks.
        lenient().when(request.getRequestURI()).thenReturn(uri);
    }

    private UsernamePasswordCredential credential(String username, String password) {
        loginForm("POST", LOGIN_URI, username, password);
        return UsernamePasswordCredential.from(request);
    }

    @Nested
    @DisplayName("#from(HttpServletRequest)")
    class From {

        @ParameterizedTest(name = "{0} {1} user=\"{2}\" pass=\"{3}\" -> {4}")
        @CsvSource(delimiter = '|', value = {
                // method | uri | j_username | j_password | expected
                "POST|/admin/osgi_j_security_check|admin|Adm1n!Secret|CREDENTIAL",
                "POST|/osgi_j_security_check|admin|Adm1n!Secret|CREDENTIAL",
                "POST|osgi_j_security_check|admin|Adm1n!Secret|CREDENTIAL",
                "POST|/ctx/admin/osgi_j_security_check|admin|Adm1n!Secret|CREDENTIAL",
                "POST|/admin/osgi_j_security_check|admin|admin|CREDENTIAL",
                "POST|/admin/osgi_j_security_check|a|b|CREDENTIAL",
                "GET|/admin/osgi_j_security_check|admin|Adm1n!Secret|NULL",
                "PUT|/admin/osgi_j_security_check|admin|Adm1n!Secret|NULL",
                "DELETE|/admin/osgi_j_security_check|admin|Adm1n!Secret|NULL",
                "HEAD|/admin/osgi_j_security_check|admin|Adm1n!Secret|NULL",
                "OPTIONS|/admin/osgi_j_security_check|admin|Adm1n!Secret|NULL",
                "TRACE|/admin/osgi_j_security_check|admin|Adm1n!Secret|NULL",
                "post|/admin/osgi_j_security_check|admin|Adm1n!Secret|NULL",
                "Post|/admin/osgi_j_security_check|admin|Adm1n!Secret|NULL",
                "POST|/admin/osgi_j_security|admin|Adm1n!Secret|NULL",
                "POST|/admin/osgi_j_security_check/|admin|Adm1n!Secret|NULL",
                "POST|/admin/login|admin|Adm1n!Secret|NULL",
                "POST|/admin/OSGI_J_SECURITY_CHECK|admin|Adm1n!Secret|NULL",
                "POST|/admin/osgi_j_security_check||Adm1n!Secret|NULL",
                "POST|/admin/osgi_j_security_check|admin||NULL",
                "POST|/admin/osgi_j_security_check|||NULL"
        })
        void acceptsOnlyAPostToTheLoginUriWithBothParameters(String method, String uri, String username,
                                                             String password, String expected) {
            loginForm(method, uri, username, password);
            UsernamePasswordCredential credential = UsernamePasswordCredential.from(request);
            if ("CREDENTIAL".equals(expected)) {
                assertNotNull(credential, method + " " + uri);
                assertEquals(username, credential.getUsername());
                assertArrayEquals(password.toCharArray(), credential.getPassword());
            } else {
                assertNull(credential, method + " " + uri + " must not produce a credential");
            }
        }

        @Test
        @DisplayName("a null password parameter is rejected, isNoneEmpty covers null")
        void nullPasswordIsRejected() {
            loginForm("POST", LOGIN_URI, USERNAME, null);
            assertNull(UsernamePasswordCredential.from(request));
        }

        @Test
        @DisplayName("a null username parameter is rejected")
        void nullUsernameIsRejected() {
            loginForm("POST", LOGIN_URI, null, PASSWORD);
            assertNull(UsernamePasswordCredential.from(request));
        }

        @Test
        @DisplayName("SUSPECTED BUG: whitespace only credentials are accepted, isNoneEmpty is not isNoneBlank")
        void whitespaceOnlyCredentialsAreAccepted() {
            UsernamePasswordCredential credential = credential(" ", " ");
            assertNotNull(credential);
            assertEquals(" ", credential.getUsername());
            assertArrayEquals(new char[]{' '}, credential.getPassword());
        }

        @Test
        @DisplayName("the password char array is a copy, the request parameter cannot be corrupted")
        void passwordIsACopyOfTheParameter() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            credential.getPassword()[0] = 'X';
            assertArrayEquals(PASSWORD.toCharArray(), credential(USERNAME, PASSWORD).getPassword());
        }

        @ParameterizedTest(name = "request URI \"{0}\" does not end with the login suffix")
        @ValueSource(strings = {"/admin/security_check", "/admin/OSGI_J_SECURITY_CHECK", "/admin", "/"})
        void uriMustEndWithTheLoginSuffix(String uri) {
            loginForm("POST", uri, USERNAME, PASSWORD);
            assertNull(UsernamePasswordCredential.from(request));
        }
    }

    @Nested
    @DisplayName("#getUsername() / #getPassword()")
    class Accessors {

        @Test
        @DisplayName("the same array instance is handed out on every call")
        void passwordArrayIsShared() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            assertSame(credential.getPassword(), credential.getPassword());
        }

        @Test
        @DisplayName("mutating the shared array changes the credential, it is not defensively copied")
        void mutatingTheArrayChangesTheCredential() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            credential.getPassword()[0] = 'X';
            assertNotEquals(credential(USERNAME, PASSWORD), credential);
        }
    }

    @Nested
    @DisplayName("#clear()")
    class Clear {

        @Test
        @DisplayName("zeroes the password characters and hands back an empty array")
        void zeroesThePassword() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            char[] handedOut = credential.getPassword();

            credential.clear();

            assertEquals(0, credential.getPassword().length);
            assertArrayEquals(new char[PASSWORD.length()], handedOut,
                    "the characters must be overwritten with NUL, not merely dropped");
        }

        @Test
        @DisplayName("a second call takes the empty-array short circuit and stays empty")
        void isIdempotent() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            credential.clear();
            credential.clear();
            assertEquals(0, credential.getPassword().length);
        }

        @Test
        @DisplayName("a cleared credential no longer equals the original one")
        void clearedCredentialNoLongerEqualsTheOriginal() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            UsernamePasswordCredential same = credential(USERNAME, PASSWORD);
            assertEquals(credential, same);
            credential.clear();
            assertNotEquals(credential, same);
        }
    }

    @Nested
    @DisplayName("#equals(Object) / #hashCode()")
    class EqualsAndHashCode {

        @Test
        @DisplayName("same username and same password are equal")
        void equalForIdenticalState() {
            assertEquals(credential(USERNAME, PASSWORD), credential(USERNAME, PASSWORD));
        }

        @Test
        @DisplayName("a different password is not equal")
        void notEqualForDifferentPassword() {
            assertNotEquals(credential(USERNAME, PASSWORD), credential(USERNAME, "other"));
        }

        @Test
        @DisplayName("a different username is not equal")
        void notEqualForDifferentUsername() {
            assertNotEquals(credential(USERNAME, PASSWORD), credential("anonymous", PASSWORD));
        }

        @Test
        @DisplayName("null, a foreign type and a subclass are all rejected")
        void notEqualForNullAndForeignTypes() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            assertFalse(credential.equals(null));
            assertFalse(credential.equals(USERNAME));
            assertFalse(credential.equals(new Object()));
            // a Mockito mock is a generated subclass: equals() compares getClass(), not instanceof
            assertFalse(credential.equals(mock(UsernamePasswordCredential.class)));
        }

        @Test
        @DisplayName("an instance is always equal to itself, even after clear()")
        void reflexive() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            assertTrue(credential.equals(credential));
            credential.clear();
            assertTrue(credential.equals(credential));
        }

        @Test
        @DisplayName("symmetric for equal pairs")
        void symmetric() {
            UsernamePasswordCredential first = credential(USERNAME, PASSWORD);
            UsernamePasswordCredential second = credential(USERNAME, PASSWORD);
            assertTrue(first.equals(second));
            assertTrue(second.equals(first));
        }

        @Test
        @DisplayName("SUSPECTED BUG: hashCode() uses the username only, every password collides")
        void hashCodeIgnoresThePassword() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            assertEquals(java.util.Objects.hash(USERNAME), credential.hashCode());
            assertEquals(credential.hashCode(), credential(USERNAME, "totally-different").hashCode());
        }

        @Test
        @DisplayName("hashCode() is stable across clear(), equals() is not")
        void hashCodeIsStableAcrossClear() {
            UsernamePasswordCredential credential = credential(USERNAME, PASSWORD);
            int before = credential.hashCode();
            credential.clear();
            assertEquals(before, credential.hashCode());
        }
    }

    @Nested
    @DisplayName("Credential contract")
    class Contract {

        @Test
        @DisplayName("a username/password credential is a Credential")
        void implementsCredential() {
            Credential credential = credential(USERNAME, PASSWORD);
            assertTrue(credential instanceof UsernamePasswordCredential);
            credential.clear();
            assertEquals(0, ((UsernamePasswordCredential) credential).getPassword().length);
        }
    }
}
