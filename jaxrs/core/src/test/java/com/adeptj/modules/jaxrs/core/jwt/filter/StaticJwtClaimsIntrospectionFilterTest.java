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
import com.adeptj.modules.jaxrs.api.RequiresAuthentication;
import com.adeptj.modules.jaxrs.core.MockJaxRsRuntime;
import com.adeptj.modules.jaxrs.core.jwt.JwtSecurityContext;
import com.adeptj.modules.security.jwt.JwtClaims;
import jakarta.annotation.Priority;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.ext.Provider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static jakarta.ws.rs.Priorities.AUTHORIZATION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link StaticJwtClaimsIntrospectionFilter}: the name bound JAX-RS provider variant.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StaticJwtClaimsIntrospectionFilter")
class StaticJwtClaimsIntrospectionFilterTest {

    private final StaticJwtClaimsIntrospectionFilter filter = new StaticJwtClaimsIntrospectionFilter();

    @Mock
    private ContainerRequestContext requestContext;

    @Mock
    private SecurityContext securityContext;

    @AfterEach
    void tearDown() {
        MockJaxRsRuntime.uninstall();
    }

    @Nested
    @DisplayName("#bindJwtClaimsIntrospector / #unbindJwtClaimsIntrospector")
    class ReferenceBinding {

        @Test
        @DisplayName("bind replaces the default introspector")
        void bindReplacesDefault() {
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);

            filter.bindJwtClaimsIntrospector(introspector);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext(false));
            filter.filter(requestContext);

            verify(introspector).introspect(requestContext);
        }

        @Test
        @DisplayName("unbind of the currently bound introspector drops it")
        void unbindDropsTheBoundIntrospector() {
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(introspector);

            filter.unbindJwtClaimsIntrospector(introspector);

            assertNull(filter.claimsIntrospector);
        }

        @Test
        @DisplayName("unbind of a different instance keeps the bound one")
        void unbindOfForeignInstanceKeepsCurrent() {
            JwtClaimsIntrospector bound = mock(JwtClaimsIntrospector.class);
            JwtClaimsIntrospector stale = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(bound);

            filter.unbindJwtClaimsIntrospector(stale);

            assertSame(bound, filter.claimsIntrospector);
            verify(stale, never()).introspect(any());
        }

        @Test
        @DisplayName("rebinding after an unbind restores filtering")
        void rebindAfterUnbind() {
            JwtClaimsIntrospector first = mock(JwtClaimsIntrospector.class);
            JwtClaimsIntrospector second = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(first);
            filter.unbindJwtClaimsIntrospector(first);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext(false));

            filter.bindJwtClaimsIntrospector(second);
            filter.filter(requestContext);

            verify(second).introspect(requestContext);
            verify(first, never()).introspect(any());
        }

        @Test
        @DisplayName("SUSPECTED BUG: after the last introspector is unbound the filter throws "
                + "NullPointerException instead of answering 401")
        void unboundIntrospectorRaisesNpe() {
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(introspector);
            filter.unbindJwtClaimsIntrospector(introspector);
            MockJaxRsRuntime.install();
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext(false));

            assertThrows(NullPointerException.class, () -> filter.filter(requestContext));
            verify(requestContext, never()).abortWith(any());
        }
    }

    @Nested
    @DisplayName("inherited filtering behaviour")
    class Filtering {

        @Test
        @DisplayName("aborts with 401 for a non JWT secured request without touching the introspector")
        void abortsForNonJwtRequest() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            Response.ResponseBuilder builder = MockJaxRsRuntime.install(unauthorized);
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(introspector);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);

            filter.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
            verify(builder).status((Response.StatusType) Response.Status.UNAUTHORIZED);
            verify(introspector, never()).introspect(any());
        }

        @Test
        @DisplayName("without any binding the default introspector rejects an expired Jwt")
        void defaultIntrospectorRejectsExpiredJwt() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext(true));

            filter.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
        }
    }

    @Nested
    @DisplayName("whiteboard metadata")
    class Metadata {

        @Test
        @DisplayName("is a JAX-RS provider bound to the AUTHORIZATION priority")
        void isAnAuthorizationPriorityProvider() {
            assertInstanceOf(ContainerRequestFilter.class, filter);
            assertInstanceOf(JwtClaimsIntrospectionFilter.class, filter);
            assertNotNull(StaticJwtClaimsIntrospectionFilter.class.getAnnotation(Provider.class));
            assertEquals(AUTHORIZATION,
                    StaticJwtClaimsIntrospectionFilter.class.getAnnotation(Priority.class).value());
        }

        @Test
        @DisplayName("is name bound with @RequiresAuthentication")
        void isNameBoundWithRequiresAuthentication() {
            assertNotNull(StaticJwtClaimsIntrospectionFilter.class.getAnnotation(RequiresAuthentication.class));
        }

        @Test
        @DisplayName("the AUTHORIZATION priority really is 2000")
        void authorizationPriorityValue() {
            assertEquals(2000, AUTHORIZATION);
        }
    }

    private static JwtClaims claims(boolean expired) {
        Map<String, Object> raw = new HashMap<>();
        raw.put("sub", "alice");
        JwtClaims claims = new JwtClaims(raw);
        claims.setExpired(expired);
        return claims;
    }

    private static JwtSecurityContext jwtSecurityContext(boolean expired) {
        return new JwtSecurityContext(claims(expired), true);
    }
}
