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

package com.adeptj.modules.security.oauth.jaxrs;

import com.adeptj.modules.jaxrs.api.JaxRSResource;
import com.adeptj.modules.security.oauth.NoSuchOAuthProviderException;
import com.adeptj.modules.security.oauth.OAuthAccessToken;
import com.adeptj.modules.security.oauth.OAuthAccessTokenConsumer;
import com.adeptj.modules.security.oauth.OAuthProvider;
import com.adeptj.modules.security.oauth.OAuthProviderException;
import com.adeptj.modules.security.oauth.OAuthProviderService;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link OAuthCallbackResource}.
 *
 * <p>This is the endpoint the OAuth2 provider bounces the user back to with an authorization code. It
 * exchanges the code, hands the token to the application's {@link OAuthAccessTokenConsumer} and
 * redirects to wherever the consumer says. Because that is the leg where a stolen or replayed code
 * arrives, what happens on the failure paths matters more than the happy path.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OAuthCallbackResource")
class OAuthCallbackResourceTest {

    private static final String PROVIDER = "github";

    private static final String CODE = "1994706e6de7fa97a93d";

    private static final String TARGET = "https://app.example.com/welcome";

    @Mock
    private OAuthProviderService providerService;

    @Mock
    private OAuthProvider provider;

    @Mock
    private OAuthAccessTokenConsumer accessTokenConsumer;

    private OAuthCallbackResource resource;

    private OAuthAccessToken token;

    @BeforeEach
    void setUp() {
        resource = new OAuthCallbackResource(providerService, accessTokenConsumer);
        token = new OAuthAccessToken("gho_access", "bearer", 3600, "ghr_refresh", "read:user");
    }

    private void exchangeSucceeds(String targetLocation) {
        when(providerService.getProvider(PROVIDER)).thenReturn(provider);
        when(provider.getAccessToken(CODE)).thenReturn(token);
        when(accessTokenConsumer.consume(token)).thenReturn(targetLocation);
    }

    @Nested
    @DisplayName("#handleCallback(String, String)")
    class HandleCallback {

        @Test
        @DisplayName("answers 303 See Other with the location the consumer asked for")
        void seeOtherToTheConsumerLocation() {
            exchangeSucceeds(TARGET);

            Response response = resource.handleCallback(PROVIDER, CODE);

            assertEquals(Response.Status.SEE_OTHER.getStatusCode(), response.getStatus());
            assertEquals(303, response.getStatus());
            assertEquals(URI.create(TARGET), response.getLocation());
            response.close();
        }

        @Test
        @DisplayName("the token the provider produced is the token the consumer receives")
        void handsOverTheSameToken() {
            exchangeSucceeds(TARGET);

            resource.handleCallback(PROVIDER, CODE).close();

            verify(provider).getAccessToken(CODE);
            verify(accessTokenConsumer).consume(token);
        }

        @Test
        @DisplayName("the steps happen in order: look up, exchange, consume, redirect")
        void stepsInOrder() {
            exchangeSucceeds(TARGET);

            resource.handleCallback(PROVIDER, CODE).close();

            InOrder inOrder = inOrder(providerService, provider, accessTokenConsumer);
            inOrder.verify(providerService).getProvider(PROVIDER);
            inOrder.verify(provider).getAccessToken(CODE);
            inOrder.verify(accessTokenConsumer).consume(token);
        }

        @Test
        @DisplayName("no redirect body is produced")
        void carriesNoEntity() {
            exchangeSucceeds(TARGET);

            try (Response response = resource.handleCallback(PROVIDER, CODE)) {
                assertFalse(response.hasEntity());
                assertNull(response.getEntity());
            }
        }

        @ParameterizedTest(name = "provider \"{0}\" and code \"{1}\" are passed through unchanged")
        @CsvSource(delimiter = '|', value = {
                "github|1994706e6de7fa97a93d",
                "google|ya29.a0AfH6SMB",
                "facebook|AQQVc9x8lZe1lYh",
                "linkedin|AQWm7n2-Zx9AbCd"
        })
        void providerAndCodeArePassedThrough(String providerName, String code) {
            OAuthAccessToken exchanged = new OAuthAccessToken("at", "bearer", 1, null, null);
            when(providerService.getProvider(providerName)).thenReturn(provider);
            when(provider.getAccessToken(code)).thenReturn(exchanged);
            when(accessTokenConsumer.consume(exchanged)).thenReturn(TARGET);

            try (Response response = resource.handleCallback(providerName, code)) {
                assertEquals(URI.create(TARGET), response.getLocation());
            }
            verify(provider).getAccessToken(code);
            verify(accessTokenConsumer).consume(exchanged);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("SUSPECTED BUG: a missing code is exchanged anyway instead of being refused")
        void missingCodeIsNotRefused(String code) {
            OAuthAccessToken exchanged = new OAuthAccessToken("at", "bearer", null, null, null);
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            when(provider.getAccessToken(code)).thenReturn(exchanged);
            when(accessTokenConsumer.consume(exchanged)).thenReturn(TARGET);

            try (Response response = resource.handleCallback(PROVIDER, code)) {
                assertEquals(URI.create(TARGET), response.getLocation());
            }
            verify(provider).getAccessToken(code);
        }

        @Test
        @DisplayName("SUSPECTED BUG: an unknown provider escapes as an unmapped exception instead of a 404")
        void unknownProviderIsNotMapped() {
            NoSuchOAuthProviderException cause = new NoSuchOAuthProviderException("no such provider");
            when(providerService.getProvider(PROVIDER)).thenThrow(cause);

            assertSame(cause, assertThrows(NoSuchOAuthProviderException.class,
                    () -> resource.handleCallback(PROVIDER, CODE)));
            verify(accessTokenConsumer, never()).consume(any());
        }

        @Test
        @DisplayName("a failed code exchange never reaches the consumer")
        void failedExchangeNeverReachesTheConsumer() {
            OAuthProviderException cause = new OAuthProviderException("code already used");
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            when(provider.getAccessToken(CODE)).thenThrow(cause);

            assertSame(cause, assertThrows(OAuthProviderException.class,
                    () -> resource.handleCallback(PROVIDER, CODE)));
            verifyNoInteractions(accessTokenConsumer);
        }

        @Test
        @DisplayName("an exception from the application consumer is not turned into a redirect")
        void consumerFailureIsNotMapped() {
            IllegalStateException cause = new IllegalStateException("profile service is down");
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            when(provider.getAccessToken(CODE)).thenReturn(token);
            when(accessTokenConsumer.consume(token)).thenThrow(cause);

            assertSame(cause, assertThrows(IllegalStateException.class,
                    () -> resource.handleCallback(PROVIDER, CODE)));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a consumer that returns null takes the callback down with a NullPointerException")
        void nullTargetIsANullPointerException() {
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            when(provider.getAccessToken(CODE)).thenReturn(token);
            when(accessTokenConsumer.consume(token)).thenReturn(null);

            assertThrows(NullPointerException.class, () -> resource.handleCallback(PROVIDER, CODE));
        }

        @Test
        @DisplayName("a relative target from the consumer is sent as the Location verbatim")
        void relativeTargetIsAcceptedAsALocation() {
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            when(provider.getAccessToken(CODE)).thenReturn(token);
            when(accessTokenConsumer.consume(token)).thenReturn("/welcome");

            // The consumer, not the resource, decides where the browser lands, and a relative
            // reference is accepted without any check that it is same-origin or absolute.
            try (Response response = resource.handleCallback(PROVIDER, CODE)) {
                assertEquals(URI.create("/welcome"), response.getLocation());
            }
        }

        @Test
        @DisplayName("a malformed target from the consumer surfaces as an IllegalArgumentException")
        void malformedTargetIsAnIllegalArgumentException() {
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            when(provider.getAccessToken(CODE)).thenReturn(token);
            when(accessTokenConsumer.consume(token)).thenReturn("https://app.example.com/a b");

            assertThrows(IllegalArgumentException.class, () -> resource.handleCallback(PROVIDER, CODE));
        }

        @Test
        @DisplayName("every callback asks for a fresh exchange, the token is never reused")
        void everyCallbackExchangesAgain() {
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            OAuthAccessToken first = new OAuthAccessToken("at-1", "bearer", 1, null, null);
            OAuthAccessToken second = new OAuthAccessToken("at-2", "bearer", 2, null, null);
            when(provider.getAccessToken(CODE)).thenReturn(first, second);
            when(accessTokenConsumer.consume(first)).thenReturn("https://app.example.com/1");
            when(accessTokenConsumer.consume(second)).thenReturn("https://app.example.com/2");

            try (Response firstResponse = resource.handleCallback(PROVIDER, CODE)) {
                assertEquals(URI.create("https://app.example.com/1"), firstResponse.getLocation());
            }
            try (Response secondResponse = resource.handleCallback(PROVIDER, CODE)) {
                assertEquals(URI.create("https://app.example.com/2"), secondResponse.getLocation());
            }
        }
    }

    @Nested
    @DisplayName("JAX-RS annotations")
    class JaxRsAnnotations {

        @Test
        @DisplayName("the class is mapped under /oauth/callback/{provider}")
        void classPath() {
            Path path = OAuthCallbackResource.class.getAnnotation(Path.class);
            assertNotNull(path);
            assertEquals("/oauth/callback/{provider}", path.value());
        }

        @Test
        @DisplayName("the resource method is a GET returning a Response")
        void methodIsAGetReturningAResponse() throws NoSuchMethodException {
            Method method = OAuthCallbackResource.class
                    .getDeclaredMethod("handleCallback", String.class, String.class);
            assertNotNull(method.getAnnotation(GET.class));
            assertEquals(Response.class, method.getReturnType());
        }

        @Test
        @DisplayName("the provider comes from the path and the code from the query")
        void parameterBindings() throws NoSuchMethodException {
            Method method = OAuthCallbackResource.class
                    .getDeclaredMethod("handleCallback", String.class, String.class);
            Annotation[] first = method.getParameterAnnotations()[0];
            Annotation[] second = method.getParameterAnnotations()[1];
            assertInstanceOf(PathParam.class, first[0]);
            assertEquals("provider", ((PathParam) first[0]).value());
            assertInstanceOf(QueryParam.class, second[0]);
            assertEquals("code", ((QueryParam) second[0]).value());
        }

        @Test
        @DisplayName("there is exactly one resource method")
        void singleResourceMethod() {
            assertEquals(1, Arrays.stream(OAuthCallbackResource.class.getDeclaredMethods())
                    .filter(method -> method.isAnnotationPresent(GET.class)).count());
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("is constructed with the provider service first and the token consumer second")
        void constructorParameterOrder() {
            assertEquals(2, OAuthCallbackResource.class.getDeclaredConstructors()[0].getParameterCount());
            assertEquals(OAuthProviderService.class,
                    OAuthCallbackResource.class.getDeclaredConstructors()[0].getParameterTypes()[0]);
            assertEquals(OAuthAccessTokenConsumer.class,
                    OAuthCallbackResource.class.getDeclaredConstructors()[0].getParameterTypes()[1]);
        }

        @Test
        @DisplayName("the AdeptJ @JaxRSResource marker is CLASS retention")
        void jaxRsResourceMarkerIsNotRuntimeVisible() {
            assertNull(OAuthCallbackResource.class.getAnnotation(JaxRSResource.class));
            assertEquals(RetentionPolicy.CLASS, JaxRSResource.class.getAnnotation(Retention.class).value());
        }

        @Test
        @DisplayName("holds nothing but the logger and the two injected collaborators")
        void holdsNoOtherCollaborator() {
            assertEquals(3, OAuthCallbackResource.class.getDeclaredFields().length);
            for (Field field : OAuthCallbackResource.class.getDeclaredFields()) {
                assertTrue(Modifier.isPrivate(field.getModifiers()), field.getName());
            }
        }

        @Test
        @DisplayName("a resource that is never called touches none of its collaborators")
        void untouchedResource() {
            new OAuthCallbackResource(providerService, accessTokenConsumer);
            verifyNoInteractions(providerService, accessTokenConsumer);
        }
    }
}
