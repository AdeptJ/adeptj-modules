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

import com.adeptj.modules.jaxrs.core.MockJaxRsRuntime;
import jakarta.ws.rs.core.Cookie;
import jakarta.ws.rs.core.NewCookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link JwtCookieService}.
 *
 * <p>{@link NewCookie} resolves a {@code RuntimeDelegate} in its static initializer, therefore a mocked
 * delegate is installed before any cookie is created. No REST runtime is started: the delegate only
 * produces header delegates, which the production code never uses.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("JwtCookieService")
class JwtCookieServiceTest {

    @Mock(lenient = true)
    private JwtCookieConfig config;

    private JwtCookieService cookieService;

    @BeforeEach
    void setUp() {
        MockJaxRsRuntime.install();
        when(config.name()).thenReturn("ADEPTJ-JWT");
        when(config.enabled()).thenReturn(true);
        when(config.domain()).thenReturn("adeptj.com");
        when(config.path()).thenReturn("/api");
        when(config.comment()).thenReturn("AdeptJ JWT Cookie");
        when(config.max_age()).thenReturn(1800);
        when(config.secure()).thenReturn(true);
        when(config.http_only()).thenReturn(true);
        cookieService = new JwtCookieService(config);
    }

    @AfterEach
    void tearDown() {
        MockJaxRsRuntime.uninstall();
    }

    @Nested
    @DisplayName("#getJwtCookieName()")
    class GetJwtCookieName {

        @Test
        void returnsTheConfiguredName() {
            assertEquals("ADEPTJ-JWT", cookieService.getJwtCookieName());
        }

        @Test
        @DisplayName("reflects the configuration handed in by @Modified")
        void reflectsUpdatedConfiguration() {
            JwtCookieConfig updated = mock(JwtCookieConfig.class);
            when(updated.name()).thenReturn("REFRESHED-JWT");

            cookieService.update(updated);

            assertEquals("REFRESHED-JWT", cookieService.getJwtCookieName());
        }
    }

    @Nested
    @DisplayName("#isJwtCookieEnabled()")
    class IsJwtCookieEnabled {

        @ParameterizedTest(name = "enabled()={0}")
        @CsvSource({"true, true", "false, false"})
        void returnsTheConfiguredFlag(boolean enabled, boolean expected) {
            JwtCookieConfig own = mock(JwtCookieConfig.class);
            when(own.enabled()).thenReturn(enabled);
            JwtCookieService service = new JwtCookieService(own);

            assertEquals(expected, service.isJwtCookieEnabled());
        }

        @Test
        void reflectsUpdatedConfiguration() {
            JwtCookieConfig updated = mock(JwtCookieConfig.class);
            when(updated.enabled()).thenReturn(false);

            cookieService.update(updated);

            assertFalse(cookieService.isJwtCookieEnabled());
        }
    }

    @Nested
    @DisplayName("#createJwtCookie(String)")
    class CreateJwtCookie {

        @Test
        @DisplayName("maps every configured attribute onto the NewCookie")
        void mapsAllConfiguredAttributes() {
            NewCookie cookie = cookieService.createJwtCookie("header.payload.signature");

            assertEquals("ADEPTJ-JWT", cookie.getName());
            assertEquals("header.payload.signature", cookie.getValue());
            assertEquals("adeptj.com", cookie.getDomain());
            assertEquals("/api", cookie.getPath());
            assertEquals("AdeptJ JWT Cookie", cookie.getComment());
            assertEquals(1800, cookie.getMaxAge());
            assertTrue(cookie.isSecure());
            assertTrue(cookie.isHttpOnly());
            assertEquals(NewCookie.SameSite.LAX, cookie.getSameSite());
            assertEquals(Cookie.DEFAULT_VERSION, cookie.getVersion());
        }

        @Test
        @DisplayName("SameSite is always LAX and never comes from the configuration")
        void sameSiteIsHardCodedToLax() {
            assertEquals(NewCookie.SameSite.LAX, cookieService.createJwtCookie("jwt").getSameSite());
            assertEquals(NewCookie.SameSite.LAX, cookieService.createJwtCookie("another").getSameSite());
        }

        @ParameterizedTest(name = "secure={0} httpOnly={1}")
        @CsvSource({"true, true", "false, false", "true, false", "false, true"})
        @DisplayName("secure and HttpOnly flags are passed through verbatim")
        void flagsArePassedThrough(boolean secure, boolean httpOnly) {
            JwtCookieConfig own = configured("jwt", "/", "adeptj.com", "c", 60, secure, httpOnly, true);
            JwtCookieService service = new JwtCookieService(own);

            NewCookie cookie = service.createJwtCookie("jwt");

            assertEquals(secure, cookie.isSecure());
            assertEquals(httpOnly, cookie.isHttpOnly());
        }

        @ParameterizedTest(name = "max_age={0}")
        @CsvSource({"-1, -1", "0, 0", "86400, 86400"})
        @DisplayName("max age is passed through, -1 keeps it a session cookie")
        void maxAgeIsPassedThrough(int maxAge, int expected) {
            JwtCookieConfig own = configured("jwt", "/", null, null, maxAge, false, true, true);

            assertEquals(expected, new JwtCookieService(own).createJwtCookie("jwt").getMaxAge());
        }

        @Test
        @DisplayName("DEFAULT_MAX_AGE is -1, the value the metatype default uses")
        void defaultMaxAgeIsMinusOne() {
            assertEquals(-1, NewCookie.DEFAULT_MAX_AGE);
        }

        @Test
        @DisplayName("null domain, path and comment are accepted and stay null")
        void nullOptionalAttributesStayNull() {
            JwtCookieConfig own = configured("jwt", null, null, null, NewCookie.DEFAULT_MAX_AGE, false, true, true);

            NewCookie cookie = new JwtCookieService(own).createJwtCookie("jwt");

            assertNull(cookie.getDomain());
            assertNull(cookie.getPath());
            assertNull(cookie.getComment());
        }

        @Test
        @DisplayName("a null Jwt value is accepted verbatim")
        void nullJwtValueIsAccepted() {
            assertNull(cookieService.createJwtCookie(null).getValue());
        }

        @Test
        @DisplayName("the Jwt value is not trimmed or escaped in any way")
        void valueIsNotAltered() {
            String jwt = "  a.b.c  ";

            assertEquals(jwt, cookieService.createJwtCookie(jwt).getValue());
        }

        @Test
        @DisplayName("a null cookie name is rejected by the jakarta builder")
        void nullNameIsRejected() {
            JwtCookieConfig own = mock(JwtCookieConfig.class, withSettings().lenient());
            when(own.name()).thenReturn(null);
            JwtCookieService service = new JwtCookieService(own);

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.createJwtCookie("jwt"));
            assertEquals("name==null", thrown.getMessage());
        }

        @Test
        @DisplayName("each call produces a fresh cookie from the current configuration")
        void readsConfigurationOnEveryCall() {
            cookieService.createJwtCookie("first");
            cookieService.createJwtCookie("second");

            verify(config, times(2)).name();
            verify(config, times(2)).domain();
            verify(config, times(2)).path();
            verify(config, times(2)).comment();
            verify(config, times(2)).max_age();
            verify(config, times(2)).secure();
            verify(config, times(2)).http_only();
        }

        @Test
        @DisplayName("after @Modified the new configuration is the one baked into the cookie")
        void usesUpdatedConfiguration() {
            JwtCookieConfig updated = configured("REFRESHED", "/refreshed", "refreshed.adeptj.com", "updated",
                    42, false, false, true);

            cookieService.update(updated);
            NewCookie cookie = cookieService.createJwtCookie("jwt");

            assertEquals("REFRESHED", cookie.getName());
            assertEquals("/refreshed", cookie.getPath());
            assertEquals("refreshed.adeptj.com", cookie.getDomain());
            assertEquals("updated", cookie.getComment());
            assertEquals(42, cookie.getMaxAge());
            assertFalse(cookie.isSecure());
            assertFalse(cookie.isHttpOnly());
        }
    }

    @Nested
    @DisplayName("#updatedConfiguration(@Modified)")
    class Update {

        @Test
        @DisplayName("replaces the configuration instance wholesale")
        void replacesTheConfiguration() {
            JwtCookieConfig updated = configured("A", "/b", "c.com", "d", 1, true, true, false);
            cookieService.update(updated);

            assertEquals("A", cookieService.getJwtCookieName());
            assertFalse(cookieService.isJwtCookieEnabled());
        }

        @Test
        @DisplayName("can be applied repeatedly")
        void isRepeatable() {
            cookieService.update(configured("first", "/", null, null, 1, false, false, true));
            cookieService.update(configured("second", "/", null, null, 1, false, false, true));

            assertEquals("second", cookieService.getJwtCookieName());
        }
    }

    private static JwtCookieConfig configured(String name, String path, String domain, String comment, int maxAge,
                                              boolean secure, boolean httpOnly, boolean enabled) {
        JwtCookieConfig own = mock(JwtCookieConfig.class, withSettings().lenient());
        when(own.name()).thenReturn(name);
        when(own.path()).thenReturn(path);
        when(own.domain()).thenReturn(domain);
        when(own.comment()).thenReturn(comment);
        when(own.max_age()).thenReturn(maxAge);
        when(own.secure()).thenReturn(secure);
        when(own.http_only()).thenReturn(httpOnly);
        when(own.enabled()).thenReturn(enabled);
        return own;
    }
}
