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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AbstractJwtClaimsIntrospectionFilter} through a minimal concrete subclass.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AbstractJwtClaimsIntrospectionFilter")
class AbstractJwtClaimsIntrospectionFilterTest {

    @Mock
    private ContainerRequestContext requestContext;

    @Mock
    private SecurityContext securityContext;

    private final TestFilter filter = new TestFilter();

    @BeforeEach
    void setUp() {
        filter.introspector(null);
    }

    @AfterEach
    void tearDown() {
        MockJaxRsRuntime.uninstall();
    }

    @Nested
    @DisplayName("#filter(ContainerRequestContext)")
    class Filter {

        @Test
        @DisplayName("introspects when the request is already JWT secured")
        void introspectsJwtSecuredRequest() {
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.introspector(introspector);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext());

            filter.filter(requestContext);

            verify(introspector).introspect(requestContext);
            verify(requestContext, never()).abortWith(any());
        }

        @Test
        @DisplayName("aborts with 401 when the SecurityContext is not a JwtSecurityContext")
        void abortsWhenNotJwtSecured() {
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.introspector(introspector);
            Response unauthorized = MockJaxRsRuntime.response(Response.Status.UNAUTHORIZED.getStatusCode());
            Response.ResponseBuilder builder = MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);

            filter.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
            verify(builder).status((Response.StatusType) Response.Status.UNAUTHORIZED);
            verifyNoInteractions(introspector);
        }

        @Test
        @DisplayName("aborts with 401 when there is no SecurityContext at all")
        void abortsWhenSecurityContextIsNull() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);

            filter.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
        }

        @Test
        @DisplayName("aborts with 401 for a plain Principal that is not JWT backed")
        void abortsForForeignPrincipal() {
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);

            filter.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
        }

        @Test
        @DisplayName("the introspector field is read once into a local variable before use")
        void readsTheIntrospectorFieldOnlyOnce() {
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.introspector(introspector);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext());

            filter.filter(requestContext);
            filter.filter(requestContext);

            verify(introspector, times(2)).introspect(requestContext);
        }

        @Test
        @DisplayName("the same request context instance reaches the introspector")
        void passesTheSameRequestContext() {
            JwtClaimsIntrospector introspector = mock(JwtClaimsIntrospector.class);
            filter.introspector(introspector);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext());

            filter.filter(requestContext);

            ArgumentCaptor<ContainerRequestContext> captor =
                    ArgumentCaptor.forClass(ContainerRequestContext.class);
            verify(introspector).introspect(captor.capture());
            assertSame(requestContext, captor.getValue());
        }

        @Test
        @DisplayName("SUSPECTED BUG: an unbound introspector makes the filter throw NullPointerException "
                + "instead of aborting with 401")
        void unboundIntrospectorRaisesNpe() {
            // The constructor seeds DefaultJwtClaimsIntrospector.INSTANCE, unbind... sets it back to null.
            filter.introspector(null);
            when(requestContext.getSecurityContext()).thenReturn(jwtSecurityContext());

            assertThrows(NullPointerException.class, () -> filter.filter(requestContext));
            verify(requestContext, never()).abortWith(any());
        }
    }

    @Nested
    @DisplayName("default collaborator")
    class DefaultCollaborator {

        @Test
        @DisplayName("a fresh filter delegates to DefaultJwtClaimsIntrospector.INSTANCE")
        void defaultsToTheDefaultIntrospector() {
            TestFilter fresh = new TestFilter();
            // An expired Jwt is exactly what the default introspector rejects with a 401.
            JwtSecurityContext expired = new JwtSecurityContext(claims(true), false);
            Response unauthorized = MockJaxRsRuntime.response(401);
            MockJaxRsRuntime.install(unauthorized);
            when(requestContext.getSecurityContext()).thenReturn(expired);

            fresh.filter(requestContext);

            verify(requestContext).abortWith(unauthorized);
        }

        @Test
        @DisplayName("with the default introspector a live Jwt passes untouched")
        void defaultIntrospectorAcceptsLiveJwt() {
            TestFilter fresh = new TestFilter();
            when(requestContext.getSecurityContext()).thenReturn(new JwtSecurityContext(claims(false), true));

            fresh.filter(requestContext);

            verify(requestContext, never()).abortWith(any());
        }

        @Test
        @DisplayName("the default introspector instance is shared between filters")
        void defaultIsASharedSingleton() {
            assertEquals(DefaultJwtClaimsIntrospector.INSTANCE, new TestFilter().currentIntrospector());
        }
    }

    private static JwtClaims claims(boolean expired) {
        Map<String, Object> raw = new HashMap<>();
        raw.put("sub", "alice");
        JwtClaims claims = new JwtClaims(raw);
        claims.setExpired(expired);
        return claims;
    }

    private static JwtSecurityContext jwtSecurityContext() {
        return new JwtSecurityContext(claims(false), true);
    }

    /**
     * Minimal concrete subclass; the abstract class has no abstract methods of its own.
     */
    private static class TestFilter extends AbstractJwtClaimsIntrospectionFilter {

        void introspector(JwtClaimsIntrospector introspector) {
            this.claimsIntrospector = introspector;
        }

        JwtClaimsIntrospector currentIntrospector() {
            return this.claimsIntrospector;
        }
    }
}
