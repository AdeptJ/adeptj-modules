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
import jakarta.annotation.Priority;
import jakarta.ws.rs.container.ContainerRequestContext;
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link DynamicJwtClaimsIntrospectionFilter}: the variant registered programmatically by
 * {@link com.adeptj.modules.jaxrs.core.jwt.feature.JwtDynamicFeature}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DynamicJwtClaimsIntrospectionFilter")
class DynamicJwtClaimsIntrospectionFilterTest {

    private final DynamicJwtClaimsIntrospectionFilter filter = new DynamicJwtClaimsIntrospectionFilter();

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
        @DisplayName("a bound introspector is used for JWT secured requests")
        void boundIntrospectorIsUsed() {
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(introspector);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext(false));

            filter.filter(requestContext);

            verify(introspector).introspect(requestContext);
            verify(requestContext, never()).abortWith(any());
        }

        @Test
        @DisplayName("DYNAMIC policy: unbind clears only when it is the very same instance")
        void unbindMatchesOnIdentity() {
            JwtClaimsIntrospector bound = mock(JwtClaimsIntrospector.class);
            JwtClaimsIntrospector stale = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(bound);

            filter.unbindJwtClaimsIntrospector(stale);
            assertSame(bound, filter.claimsIntrospector);

            filter.unbindJwtClaimsIntrospector(bound);
            assertNull(filter.claimsIntrospector);
        }

        @Test
        @DisplayName("a null introspector passed to unbind leaves the bound one alone")
        void unbindWithNullIsIgnored() {
            JwtClaimsIntrospector bound = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(bound);

            filter.unbindJwtClaimsIntrospector(null);

            assertSame(bound, filter.claimsIntrospector);
        }

        @Test
        @DisplayName("bind may be called again while unbinding, the newest instance wins")
        void newestBindWins() {
            JwtClaimsIntrospector first = mock(JwtClaimsIntrospector.class);
            JwtClaimsIntrospector second = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(first);
            filter.bindJwtClaimsIntrospector(second);

            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext(false));
            filter.filter(requestContext);

            verify(second).introspect(requestContext);
            verify(first, never()).introspect(any());
        }

        @Test
        @DisplayName("SUSPECTED BUG: after unbind the JWT path throws NullPointerException instead of 401")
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
        @DisplayName("aborts with 401 when the SecurityContext is not a JwtSecurityContext")
        void abortsForNonJwtRequest() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            Response.ResponseBuilder builder = MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);

            filter.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
            verify(builder).status((Response.StatusType) Response.Status.UNAUTHORIZED);
        }

        @Test
        @DisplayName("a non JWT request is rejected even when an introspector is bound")
        void nonJwtRequestNeverReachesIntrospector() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.bindJwtClaimsIntrospector(introspector);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);

            filter.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
            verify(introspector, never()).introspect(any());
        }

        @Test
        @DisplayName("unbound, the default introspector rejects an expired Jwt with 401")
        void defaultIntrospectorRejectsExpiredJwt() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext(true));

            filter.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
        }

        @Test
        @DisplayName("unbound, the default introspector accepts a live Jwt")
        void defaultIntrospectorAcceptsLiveJwt() {
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext(false));

            filter.filter(requestContext);

            verify(requestContext, never()).abortWith(any());
        }
    }

    @Nested
    @DisplayName("registration model")
    class RegistrationModel {

        @Test
        @DisplayName("is NOT a whiteboard @Provider and carries no @Priority: it is registered per mapping")
        void isNotAnAnnotatedProvider() {
            assertNull(DynamicJwtClaimsIntrospectionFilter.class.getAnnotation(Provider.class));
            assertNull(DynamicJwtClaimsIntrospectionFilter.class.getAnnotation(Priority.class));
        }

        @Test
        @DisplayName("is still a JwtClaimsIntrospectionFilter service")
        void isAJwtClaimsIntrospectionFilter() {
            assertInstanceOf(JwtClaimsIntrospectionFilter.class, filter);
        }

        @Test
        @DisplayName("extends the same abstract base as the static variant")
        void sharesTheAbstractBase() {
            assertSame(AbstractJwtClaimsIntrospectionFilter.class,
                    DynamicJwtClaimsIntrospectionFilter.class.getSuperclass());
            assertArrayEquals(new Class<?>[0], DynamicJwtClaimsIntrospectionFilter.class.getInterfaces());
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
