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

package com.adeptj.modules.jaxrs.core;

import com.adeptj.modules.jaxrs.core.jwt.JwtPrincipal;
import com.adeptj.modules.jaxrs.core.jwt.JwtSecurityContext;
import com.adeptj.modules.security.jwt.JwtClaims;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.security.Principal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link SecurityContextUtil}.
 *
 * <p>{@link JwtClaims} is a plain POJO so real instances are used; only the JAX-RS contexts are mocked.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SecurityContextUtil")
class SecurityContextUtilTest {

    @Mock
    private SecurityContext securityContext;

    @Mock
    private ContainerRequestContext requestContext;

    @Nested
    @DisplayName("#getJwtPrincipal(SecurityContext)")
    class GetJwtPrincipal {

        @Test
        @DisplayName("returns the very same JwtPrincipal the context holds")
        void returnsTheSameJwtPrincipal() {
            JwtPrincipal principal = jwtPrincipal("alice", false);
            when(securityContext.getUserPrincipal()).thenReturn(principal);

            assertSame(principal, SecurityContextUtil.getJwtPrincipal(securityContext));
        }

        @Test
        @DisplayName("returns null for a principal that is not a JwtPrincipal")
        void returnsNullForForeignPrincipal() {
            when(securityContext.getUserPrincipal()).thenReturn(mock(Principal.class));

            assertNull(SecurityContextUtil.getJwtPrincipal(securityContext));
        }

        @Test
        @DisplayName("returns null when the request is unauthenticated")
        void returnsNullWhenUnauthenticated() {
            when(securityContext.getUserPrincipal()).thenReturn(null);

            assertNull(SecurityContextUtil.getJwtPrincipal(securityContext));
        }

        @Test
        @DisplayName("a JwtSecurityContext without a sub claim still yields its (unnamed) principal")
        void jwtPrincipalWithoutSubjectIsStillReturned() {
            JwtPrincipal unnamed = jwtPrincipal(null, false);
            JwtSecurityContext context = new JwtSecurityContext(claims(null, false), false);

            assertSame(context.getUserPrincipal(), SecurityContextUtil.getJwtPrincipal(context));
            assertNull(unnamed.getName());
        }

        @Test
        @DisplayName("the @NotNull contract on the parameter is enforced only by an implicit NPE")
        void nullSecurityContextRaisesNpe() {
            assertThrows(NullPointerException.class, () -> SecurityContextUtil.getJwtPrincipal(null));
        }
    }

    @Nested
    @DisplayName("#isUserPrincipalNullOrJwtExpired(ContainerRequestContext)")
    class IsUserPrincipalNullOrJwtExpired {

        @Test
        @DisplayName("true when the request carries no principal at all")
        void trueWhenNoPrincipal() {
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(securityContext.getUserPrincipal()).thenReturn(null);

            assertTrue(SecurityContextUtil.isUserPrincipalNullOrJwtExpired(requestContext));
        }

        @Test
        @DisplayName("true when the principal is not a JwtPrincipal")
        void trueForForeignPrincipal() {
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(securityContext.getUserPrincipal()).thenReturn(mock(Principal.class));

            assertTrue(SecurityContextUtil.isUserPrincipalNullOrJwtExpired(requestContext));
        }

        @Test
        @DisplayName("true when the principal holds an expired Jwt")
        void trueForExpiredJwt() {
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(securityContext.getUserPrincipal()).thenReturn(jwtPrincipal("alice", true));

            assertTrue(SecurityContextUtil.isUserPrincipalNullOrJwtExpired(requestContext));
        }

        @Test
        @DisplayName("false for a live Jwt principal")
        void falseForLiveJwt() {
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(securityContext.getUserPrincipal()).thenReturn(jwtPrincipal("alice", false));

            assertEquals(false, SecurityContextUtil.isUserPrincipalNullOrJwtExpired(requestContext));
        }

        @Test
        @DisplayName("an empty claims map means there is no subject, so the user principal is still a JwtPrincipal")
        void emptyClaimsStillProduceAJwtPrincipal() {
            JwtSecurityContext context = new JwtSecurityContext(new JwtClaims(new HashMap<>()), true);
            when(requestContext.getSecurityContext()).thenReturn(context);

            assertEquals(false, SecurityContextUtil.isUserPrincipalNullOrJwtExpired(requestContext));
        }

        @ParameterizedTest(name = "{0} expired={1} -> {2}")
        @CsvSource({
                "alice, false, false",
                "alice, true, true",
                "'', false, false",
                "'', true, true"
        })
        @DisplayName("the decision depends only on presence + expiry, not on the subject value")
        void decisionDependsOnlyOnPresenceAndExpiry(String subject, boolean expired, boolean expected) {
            JwtSecurityContext context = new JwtSecurityContext(claims(subject, expired), false);
            when(requestContext.getSecurityContext()).thenReturn(context);

            assertEquals(expected, SecurityContextUtil.isUserPrincipalNullOrJwtExpired(requestContext));
        }

        @Test
        @DisplayName("a null request context raises NullPointerException")
        void nullRequestContextRaisesNpe() {
            assertThrows(NullPointerException.class,
                    () -> SecurityContextUtil.isUserPrincipalNullOrJwtExpired(null));
        }
    }

    @Nested
    @DisplayName("utility type shape")
    class UtilityTypeShape {

        @Test
        void isAFinalClassWithOnlyAPrivateNoArgConstructor() throws Exception {
            assertTrue(Modifier.isFinal(SecurityContextUtil.class.getModifiers()));
            Constructor<?>[] declared = SecurityContextUtil.class.getDeclaredConstructors();
            assertEquals(1, declared.length);
            assertTrue(Modifier.isPrivate(declared[0].getModifiers()));
            assertEquals(0, declared[0].getParameterCount());
            assertEquals(0, SecurityContextUtil.class.getDeclaredFields().length);
        }

        @Test
        void thePrivateConstructorIsStillReachableReflectively() throws Exception {
            Constructor<?> constructor = SecurityContextUtil.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            assertNotNull(constructor.newInstance());
        }
    }

    private static JwtClaims claims(String subject, boolean expired) {
        Map<String, Object> claims = new HashMap<>();
        if (subject != null) {
            claims.put("sub", subject);
        }
        JwtClaims jwtClaims = new JwtClaims(claims);
        jwtClaims.setExpired(expired);
        return jwtClaims;
    }

    private static JwtPrincipal jwtPrincipal(String subject, boolean expired) {
        return new JwtPrincipal(claims(subject, expired));
    }
}
