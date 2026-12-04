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

package com.adeptj.modules.jaxrs.core.jwt.resource;

import com.adeptj.modules.jaxrs.api.JaxRSAuthenticationOutcome;
import com.adeptj.modules.jaxrs.api.JaxRSAuthenticator;
import com.adeptj.modules.jaxrs.api.UsernamePasswordCredential;
import com.adeptj.modules.jaxrs.core.MockJaxRsRuntime;
import com.adeptj.modules.jaxrs.core.jwt.JwtCookieService;
import com.adeptj.modules.security.jwt.JwtService;
import jakarta.validation.constraints.NotEmpty;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;

import static jakarta.ws.rs.core.HttpHeaders.AUTHORIZATION;
import static jakarta.ws.rs.core.MediaType.APPLICATION_FORM_URLENCODED;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JwtAuthenticationResource}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("JwtAuthenticationResource")
class JwtAuthenticationResourceTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private JaxRSAuthenticator authenticator;

    @Mock
    private JwtCookieService jwtCookieService;

    private JwtAuthenticationResource resource;

    @BeforeEach
    void setUp() {
        MockJaxRsRuntime.install();
        resource = new JwtAuthenticationResource(jwtService, authenticator, jwtCookieService);
    }

    @AfterEach
    void tearDown() {
        MockJaxRsRuntime.uninstall();
    }

    @Nested
    @DisplayName("#createJwt(String, String)")
    class CreateJwt {

        @Test
        @DisplayName("answers 401 when the authenticator returns no outcome at all")
        void nullOutcomeIsUnauthorized() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            Response.ResponseBuilder builder = MockJaxRsRuntime.install(unauthorized);
            when(authenticator.authenticate(any())).thenReturn(null);

            Response response = resource.createJwt("alice", "s3cr3t");

            assertSame(unauthorized, response);
            assertEquals(401, response.getStatus());
            verify(builder).status((Response.StatusType) Response.Status.UNAUTHORIZED);
            verifyNoInteractions(jwtService, jwtCookieService);
        }

        @Test
        @DisplayName("answers 401 when the outcome map is empty")
        void emptyOutcomeIsUnauthorized() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            when(authenticator.authenticate(any())).thenReturn(new JaxRSAuthenticationOutcome());

            Response response = resource.createJwt("alice", "s3cr3t");

            assertSame(unauthorized, response);
            verifyNoInteractions(jwtService, jwtCookieService);
        }

        @ParameterizedTest(name = "outcome with {0} claim(s) -> unauthorized = {1}")
        @CsvSource({"0, true", "1, false", "3, false"})
        void onlyEmptinessMatters(int size, boolean expectUnauthorized) {
            JaxRSAuthenticationOutcome outcome = new JaxRSAuthenticationOutcome();
            for (int i = 0; i < size; i++) {
                outcome.addJwtClaim("claim" + i, i);
            }
            when(authenticator.authenticate(any())).thenReturn(outcome);

            if (expectUnauthorized) {
                Response unauthorized = MockJaxRsRuntime.response(401);
                MockJaxRsRuntime.install(unauthorized);

                assertSame(unauthorized, resource.createJwt("alice", "s3cr3t"));
                verifyNoInteractions(jwtService, jwtCookieService);
            } else {
                MockJaxRsRuntime.install(MockJaxRsRuntime.response(200));
                when(jwtService.createJwt("alice", outcome)).thenReturn("jwt");
                when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);

                resource.createJwt("alice", "s3cr3t");

                verify(jwtService).createJwt("alice", outcome);
            }
        }

        @Test
        @DisplayName("answers 200 with the Jwt in the Authorization header when cookies are disabled")
        void jwtIsReturnedInAuthorizationHeader() {
            JaxRSAuthenticationOutcome outcome = outcome();
            Response ok = MockJaxRsRuntime.response(200);
            Response.ResponseBuilder builder = MockJaxRsRuntime.install(ok);
            when(authenticator.authenticate(any())).thenReturn(outcome);
            when(jwtService.createJwt("alice", outcome)).thenReturn("signed.jwt.value");
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);

            Response response = resource.createJwt("alice", "s3cr3t");

            assertSame(ok, response);
            verify(builder).status((Response.StatusType) Response.Status.OK);
            verify(builder).header(AUTHORIZATION, "signed.jwt.value");
            verify(builder, never()).cookie(any(NewCookie.class));
            verify(jwtCookieService, never()).createJwtCookie(anyString());
        }

        @Test
        @DisplayName("answers 200 with the Jwt cookie, and no Authorization header, when cookies are enabled")
        void jwtIsReturnedInCookie() {
            JaxRSAuthenticationOutcome outcome = outcome();
            NewCookie cookie = new NewCookie.Builder("ADEPTJ-JWT").value("signed.jwt.value").build();
            Response ok = MockJaxRsRuntime.response(200);
            Response.ResponseBuilder builder = MockJaxRsRuntime.install(ok);
            when(authenticator.authenticate(any())).thenReturn(outcome);
            when(jwtService.createJwt("alice", outcome)).thenReturn("signed.jwt.value");
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(true);
            when(jwtCookieService.createJwtCookie("signed.jwt.value")).thenReturn(cookie);

            Response response = resource.createJwt("alice", "s3cr3t");

            assertSame(ok, response);
            verify(builder).cookie(cookie);
            verify(builder, never()).header(anyString(), any());
        }

        @Test
        @DisplayName("the credential handed to the authenticator carries username and password chars")
        void credentialCarriesTheSubmittedValues() {
            JaxRSAuthenticationOutcome outcome = outcome();
            MockJaxRsRuntime.install(MockJaxRsRuntime.response(200));
            Recording recording = new Recording(outcome);
            when(authenticator.authenticate(any())).thenAnswer(recording);
            when(jwtService.createJwt("alice", outcome)).thenReturn("jwt");
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);

            resource.createJwt("alice", "s3cr3t");

            assertArrayEquals("s3cr3t".toCharArray(), recording.passwordAtCallTime);
            assertEquals("alice", recording.usernameAtCallTime);
        }

        @Test
        @DisplayName("the password is wiped from the credential handed to the authenticator")
        void passwordIsWipedAfterAuthentication() {
            JaxRSAuthenticationOutcome outcome = outcome();
            MockJaxRsRuntime.install(MockJaxRsRuntime.response(200));
            Recording recording = new Recording(outcome);
            when(authenticator.authenticate(any())).thenAnswer(recording);
            when(jwtService.createJwt("alice", outcome)).thenReturn("jwt");
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);

            resource.createJwt("alice", "s3cr3t");

            assertEquals(0, recording.passwordAfterRequest().length, "cleared by the finally block");
        }

        @Test
        @DisplayName("the credential is always cleared, even when authentication succeeds")
        void credentialIsClearedOnSuccess() {
            JaxRSAuthenticationOutcome outcome = outcome();
            MockJaxRsRuntime.install(MockJaxRsRuntime.response(200));
            when(authenticator.authenticate(any())).thenReturn(outcome);
            when(jwtService.createJwt("alice", outcome)).thenReturn("jwt");
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);

            resource.createJwt("alice", "s3cr3t");

            assertEquals(0, passwordOfCapturedCredential().length);
        }

        @Test
        @DisplayName("the credential is cleared when the authenticator blows up, and the failure propagates")
        void credentialIsClearedOnFailure() {
            IllegalStateException failure = new IllegalStateException("user store down");
            when(authenticator.authenticate(any())).thenThrow(failure);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> resource.createJwt("alice", "s3cr3t"));

            assertSame(failure, thrown);
            assertEquals(0, passwordOfCapturedCredential().length);
            verifyNoInteractions(jwtService, jwtCookieService);
        }

        @Test
        @DisplayName("the claims handed to the JwtService are the authenticator outcome, unchanged")
        void passesTheOutcomeThroughUnchanged() {
            JaxRSAuthenticationOutcome outcome = outcome();
            MockJaxRsRuntime.install(MockJaxRsRuntime.response(200));
            when(authenticator.authenticate(any())).thenReturn(outcome);
            when(jwtService.createJwt("alice", outcome)).thenReturn("jwt");
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);

            resource.createJwt("alice", "s3cr3t");

            ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
            verify(jwtService).createJwt(eq("alice"), captor.capture());
            assertSame(outcome, captor.getValue());
            assertEquals(Set.of("sub", "roles"), outcome.keySet());
        }

        @Test
        @DisplayName("the username is forwarded verbatim, blank values included")
        void usernameIsForwardedVerbatim() {
            JaxRSAuthenticationOutcome outcome = outcome();
            MockJaxRsRuntime.install(MockJaxRsRuntime.response(200));
            when(authenticator.authenticate(any())).thenReturn(outcome);
            when(jwtService.createJwt("", outcome)).thenReturn("jwt");
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);

            resource.createJwt("", "");

            verify(jwtService).createJwt(eq(""), eq(outcome));
        }

        @Test
        @DisplayName("cookie creation happens exactly once per request")
        void createsCookieOnce() {
            JaxRSAuthenticationOutcome outcome = outcome();
            NewCookie cookie = new NewCookie.Builder("ADEPTJ-JWT").value("jwt").build();
            MockJaxRsRuntime.install(MockJaxRsRuntime.response(200));
            when(authenticator.authenticate(any())).thenReturn(outcome);
            when(jwtService.createJwt("alice", outcome)).thenReturn("jwt");
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(true);
            when(jwtCookieService.createJwtCookie("jwt")).thenReturn(cookie);

            resource.createJwt("alice", "s3cr3t");

            verify(jwtCookieService).createJwtCookie("jwt");
            verify(jwtCookieService).isJwtCookieEnabled();
        }

        @Test
        @DisplayName("a JwtService failure after successful authentication propagates to the container")
        void jwtCreationFailurePropagates() {
            when(authenticator.authenticate(any())).thenReturn(outcome());
            when(jwtService.createJwt(anyString(), anyMap())).thenThrow(new IllegalArgumentException("bad claims"));

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> resource.createJwt("alice", "s3cr3t"));

            assertEquals("bad claims", thrown.getMessage());
            verifyNoInteractions(jwtCookieService);
        }

        private char[] passwordOfCapturedCredential() {
            ArgumentCaptor<UsernamePasswordCredential> captor =
                    ArgumentCaptor.forClass(UsernamePasswordCredential.class);
            verify(authenticator).authenticate(captor.capture());
            return captor.getValue().getPassword();
        }
    }

    @Nested
    @DisplayName("resource shape")
    class ResourceShape {

        @Test
        @DisplayName("createJwt is a POST form resource taking j_username and j_password")
        void declaresTheFormParameterContract() throws Exception {
            Method createJwt = JwtAuthenticationResource.class.getMethod("createJwt", String.class, String.class);

            assertSame(Response.class, createJwt.getReturnType());
            assertNotNull(createJwt.getAnnotation(POST.class));
            assertNotNull(createJwt.getAnnotation(Consumes.class));
            assertEquals(APPLICATION_FORM_URLENCODED, createJwt.getAnnotation(Consumes.class).value()[0]);
            assertEquals("j_username", createJwt.getParameters()[0].getAnnotation(FormParam.class).value());
            assertEquals("j_password", createJwt.getParameters()[1].getAnnotation(FormParam.class).value());
            assertNotNull(createJwt.getParameters()[0].getAnnotation(NotEmpty.class));
            assertNotNull(createJwt.getParameters()[1].getAnnotation(NotEmpty.class));
        }

        @Test
        @DisplayName("the resource is class level pathed at the security check endpoint")
        void declaresTheClassPath() {
            assertEquals("/token-auth/_j_security_check",
                    JwtAuthenticationResource.class.getAnnotation(Path.class).value());
        }
    }

    /**
     * Records what the authenticator saw at call time - the credential is wiped by the resource afterwards,
     * so a plain ArgumentCaptor would only ever see the cleared state.
     */
    private static class Recording implements Answer<JaxRSAuthenticationOutcome> {

        private final JaxRSAuthenticationOutcome outcome;

        private char[] passwordAtCallTime = new char[0];

        private String usernameAtCallTime;

        private UsernamePasswordCredential credential;

        Recording(JaxRSAuthenticationOutcome outcome) {
            this.outcome = outcome;
        }

        @Override
        public JaxRSAuthenticationOutcome answer(InvocationOnMock invocation) {
            UsernamePasswordCredential submitted = invocation.getArgument(0);
            this.credential = submitted;
            this.usernameAtCallTime = submitted.getUsername();
            this.passwordAtCallTime = submitted.getPassword().clone();
            return outcome;
        }

        char[] passwordAfterRequest() {
            return credential.getPassword();
        }
    }

    private static JaxRSAuthenticationOutcome outcome() {
        JaxRSAuthenticationOutcome outcome = new JaxRSAuthenticationOutcome();
        outcome.addJwtClaim("sub", "alice");
        outcome.addRolesJwtClaim(Set.of("admin"));
        return outcome;
    }
}
