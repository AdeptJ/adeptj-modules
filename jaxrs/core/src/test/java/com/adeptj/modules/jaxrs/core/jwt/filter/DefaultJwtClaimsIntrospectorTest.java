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

package com.adeptj.modules.jaxrs.core.jwt.filter;

import com.adeptj.modules.jaxrs.api.JwtClaimsIntrospector;
import com.adeptj.modules.jaxrs.core.MockJaxRsRuntime;
import com.adeptj.modules.jaxrs.core.jwt.JwtSecurityContext;
import com.adeptj.modules.security.jwt.JwtClaims;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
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

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link DefaultJwtClaimsIntrospector}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DefaultJwtClaimsIntrospector")
class DefaultJwtClaimsIntrospectorTest {

    private final DefaultJwtClaimsIntrospector introspector = new DefaultJwtClaimsIntrospector();

    @Mock
    private ContainerRequestContext requestContext;

    @Mock
    private SecurityContext securityContext;

    @BeforeEach
    void setUp() {
        MockJaxRsRuntime.install();
    }

    @AfterEach
    void tearDown() {
        MockJaxRsRuntime.uninstall();
    }

    @Nested
    @DisplayName("#introspect(ContainerRequestContext)")
    class Introspect {

        @Test
        @DisplayName("aborts with 401 when the request has no user principal")
        void abortsWithoutPrincipal() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            Response.ResponseBuilder builder = MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(securityContext.getUserPrincipal()).thenReturn(null);

            introspector.introspect(requestContext);

            verify(requestContext).abortWith(unauthorized);
            verify(builder).status((Response.StatusType) Response.Status.UNAUTHORIZED);
        }

        @Test
        @DisplayName("aborts with 401 when the principal is not a JwtPrincipal")
        void abortsForForeignPrincipal() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(securityContext.getUserPrincipal()).thenReturn(mock(Principal.class));

            introspector.introspect(requestContext);

            verify(requestContext).abortWith(unauthorized);
        }

        @Test
        @DisplayName("aborts with 401 when the Jwt principal holds an expired Jwt")
        void abortsForExpiredJwt() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(new JwtSecurityContext(claims(true), true));

            introspector.introspect(requestContext);

            verify(requestContext).abortWith(unauthorized);
        }

        @Test
        @DisplayName("a live Jwt principal is let through untouched")
        void letsLiveJwtThrough() {
            when(requestContext.getSecurityContext()).thenReturn(new JwtSecurityContext(claims(false), true));

            introspector.introspect(requestContext);

            verify(requestContext, never()).abortWith(any());
        }

        @ParameterizedTest(name = "expired={0} -> abort={1}")
        @CsvSource({"true, true", "false, false"})
        void abortsExactlyForExpiredTokens(boolean expired, boolean expectAbort) {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(new JwtSecurityContext(claims(expired), false));

            introspector.introspect(requestContext);

            if (expectAbort) {
                verify(requestContext).abortWith(unauthorized);
            } else {
                verify(requestContext, never()).abortWith(any());
            }
        }

        @Test
        @DisplayName("an unnamed but live Jwt principal is also let through")
        void letsUnnamedLiveJwtThrough() {
            JwtClaims noSubject = new JwtClaims(new HashMap<>());
            when(requestContext.getSecurityContext()).thenReturn(new JwtSecurityContext(noSubject, false));

            introspector.introspect(requestContext);

            verify(requestContext, never()).abortWith(any());
        }

        @Test
        @DisplayName("an expired Jwt with no subject is still rejected")
        void rejectsExpiredUnnamedJwt() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            JwtClaims noSubject = new JwtClaims(new HashMap<>());
            noSubject.setExpired(true);
            when(requestContext.getSecurityContext()).thenReturn(new JwtSecurityContext(noSubject, false));

            introspector.introspect(requestContext);

            verify(requestContext).abortWith(unauthorized);
        }
    }

    @Nested
    @DisplayName("shared instance")
    class SharedInstance {

        @Test
        @DisplayName("INSTANCE is a DefaultJwtClaimsIntrospector and is reused")
        void instanceIsSingleton() {
            assertNotNull(DefaultJwtClaimsIntrospector.INSTANCE);
            assertSame(DefaultJwtClaimsIntrospector.INSTANCE, DefaultJwtClaimsIntrospector.INSTANCE);
            assertInstanceOf(JwtClaimsIntrospector.class, DefaultJwtClaimsIntrospector.INSTANCE);
        }
    }

    private static JwtClaims claims(boolean expired) {
        Map<String, Object> raw = new HashMap<>();
        raw.put("sub", "alice");
        JwtClaims claims = new JwtClaims(raw);
        claims.setExpired(expired);
        return claims;
    }
}
