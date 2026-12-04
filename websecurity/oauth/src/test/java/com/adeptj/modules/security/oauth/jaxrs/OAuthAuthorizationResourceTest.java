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
import com.adeptj.modules.security.oauth.OAuthProvider;
import com.adeptj.modules.security.oauth.OAuthProviderException;
import com.adeptj.modules.security.oauth.OAuthProviderService;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Constructor;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link OAuthAuthorizationResource}.
 *
 * <p>The resource is one line of delegation plus a redirect, so the interesting behaviour is what
 * happens around it: the status code the browser gets, and what an unconfigured or broken provider
 * does to the response. Building a JAX-RS {@code Response} needs a {@code RuntimeDelegate}; RESTEasy,
 * the implementation AdeptJ itself ships, is on the test classpath, so no server is started.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OAuthAuthorizationResource")
class OAuthAuthorizationResourceTest {

    private static final String PROVIDER = "github";

    private static final String AUTHORIZATION_URL =
            "https://github.com/login/oauth/authorize?response_type=code&client_id=test-client-id"
                    + "&redirect_uri=http%3A%2F%2Flocalhost%3A8080%2Foauth%2Fcallback%2Fgithub";

    @Mock
    private OAuthProviderService providerService;

    @Mock
    private OAuthProvider provider;

    private OAuthAuthorizationResource resource;

    @BeforeEach
    void setUp() {
        resource = new OAuthAuthorizationResource(providerService);
    }

    private void providerAnswers(String authorizationUrl) {
        when(providerService.getProvider(PROVIDER)).thenReturn(provider);
        when(provider.getAuthorizationUrl()).thenReturn(authorizationUrl);
    }

    @Nested
    @DisplayName("#redirectToAuthorizationUrl(String)")
    class RedirectToAuthorizationUrl {

        @Test
        @DisplayName("answers 303 See Other with the provider authorization url as the location")
        void seeOtherToTheAuthorizationUrl() {
            providerAnswers(AUTHORIZATION_URL);

            Response response = resource.redirectToAuthorizationUrl(PROVIDER);

            assertEquals(Response.Status.SEE_OTHER.getStatusCode(), response.getStatus());
            assertEquals(303, response.getStatus());
            assertEquals(URI.create(AUTHORIZATION_URL), response.getLocation());
            response.close();
        }

        @Test
        @DisplayName("no entity body is produced, a redirect body would only leak the url")
        void carriesNoEntity() {
            providerAnswers(AUTHORIZATION_URL);

            try (Response response = resource.redirectToAuthorizationUrl(PROVIDER)) {
                assertFalse(response.hasEntity());
                assertNull(response.getEntity());
            }
        }

        @Test
        @DisplayName("asks for exactly the named provider and nothing else")
        void asksForTheNamedProvider() {
            providerAnswers(AUTHORIZATION_URL);

            resource.redirectToAuthorizationUrl(PROVIDER).close();

            verify(providerService).getProvider(PROVIDER);
            verify(provider).getAuthorizationUrl();
            verifyNoMoreInteractions(providerService, provider);
        }

        @ParameterizedTest(name = "the path parameter \"{0}\" is handed over unchanged")
        @ValueSource(strings = {"github", "google", "facebook", "linkedin", "Git Hub", ""})
        void pathParameterIsPassedThrough(String providerName) {
            when(providerService.getProvider(providerName)).thenReturn(provider);
            when(provider.getAuthorizationUrl()).thenReturn("https://example.com/authorize");

            try (Response response = resource.redirectToAuthorizationUrl(providerName)) {
                assertEquals(URI.create("https://example.com/authorize"), response.getLocation());
            }
            verify(providerService).getProvider(providerName);
        }

        @Test
        @DisplayName("nothing is cached, every request asks the provider for a fresh url")
        void everyRequestAsksAgain() {
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            when(provider.getAuthorizationUrl()).thenReturn(AUTHORIZATION_URL, AUTHORIZATION_URL + "&n=2");

            try (Response first = resource.redirectToAuthorizationUrl(PROVIDER)) {
                assertEquals(URI.create(AUTHORIZATION_URL), first.getLocation());
            }
            try (Response second = resource.redirectToAuthorizationUrl(PROVIDER)) {
                assertEquals(URI.create(AUTHORIZATION_URL + "&n=2"), second.getLocation());
            }
            verify(provider, times(2)).getAuthorizationUrl();
        }

        @Test
        @DisplayName("SUSPECTED BUG: an unconfigured provider escapes as an unmapped exception instead of a 404")
        void unconfiguredProviderIsNotMappedTo404() {
            NoSuchOAuthProviderException cause = new NoSuchOAuthProviderException("There is no such provider");
            when(providerService.getProvider(PROVIDER)).thenThrow(cause);

            NoSuchOAuthProviderException exception = assertThrows(NoSuchOAuthProviderException.class,
                    () -> resource.redirectToAuthorizationUrl(PROVIDER));
            assertSame(cause, exception,
                    "no exception mapper is involved, so the browser gets a server error, not a 404");
            verifyNoInteractions(provider);
        }

        @Test
        @DisplayName("an OAuthProviderException from the provider is not turned into a redirect either")
        void providerFailureIsNotMapped() {
            OAuthProviderException cause = new OAuthProviderException("provider unreachable");
            when(providerService.getProvider(PROVIDER)).thenReturn(provider);
            when(provider.getAuthorizationUrl()).thenThrow(cause);

            assertSame(cause, assertThrows(OAuthProviderException.class,
                    () -> resource.redirectToAuthorizationUrl(PROVIDER)));
        }

        @Test
        @DisplayName("SUSPECTED BUG: an authorization url that is not a valid URI dies on URI.create")
        void malformedAuthorizationUrlIsAnIllegalArgumentException() {
            providerAnswers("https://github.com/login oauth/authorize?a=b c");

            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> resource.redirectToAuthorizationUrl(PROVIDER));
            assertNotNull(exception.getMessage());
            verify(provider).getAuthorizationUrl();
        }

        @Test
        @DisplayName("SUSPECTED BUG: a provider that answers with null produces a NullPointerException")
        void nullAuthorizationUrlIsANullPointerException() {
            providerAnswers(null);

            assertThrows(NullPointerException.class, () -> resource.redirectToAuthorizationUrl(PROVIDER));
        }
    }

    @Nested
    @DisplayName("JAX-RS annotations")
    class JaxRsAnnotations {

        @Test
        @DisplayName("the class is mapped under /oauth/authorize/{provider}")
        void classPath() {
            Path path = OAuthAuthorizationResource.class.getAnnotation(Path.class);
            assertNotNull(path);
            assertEquals("/oauth/authorize/{provider}", path.value());
        }

        @Test
        @DisplayName("the resource method is a GET returning a Response")
        void methodIsAGetReturningAResponse() throws NoSuchMethodException {
            Method method = OAuthAuthorizationResource.class
                    .getDeclaredMethod("redirectToAuthorizationUrl", String.class);
            assertNotNull(method.getAnnotation(GET.class));
            assertEquals(Response.class, method.getReturnType());
        }

        @Test
        @DisplayName("the only parameter is bound to the {provider} template variable")
        void templateVariableMatchesTheParameter() throws NoSuchMethodException {
            Method method = OAuthAuthorizationResource.class
                    .getDeclaredMethod("redirectToAuthorizationUrl", String.class);
            String template = OAuthAuthorizationResource.class.getAnnotation(Path.class).value();
            String variable = template.substring(template.lastIndexOf('{') + 1, template.lastIndexOf('}'));

            Annotation param = method.getParameterAnnotations()[0][0];
            assertInstanceOf(PathParam.class, param);
            assertEquals(variable, ((PathParam) param).value());
        }

        @Test
        @DisplayName("there is exactly one resource method, the resource has no other entry point")
        void singleResourceMethod() {
            assertEquals(1, Arrays.stream(OAuthAuthorizationResource.class.getDeclaredMethods())
                    .filter(method -> method.isAnnotationPresent(GET.class)).count());
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("is constructed with the OAuthProviderService and nothing else")
        void constructedWithTheProviderService() {
            assertNotNull(new OAuthAuthorizationResource(providerService));
            Constructor<?>[] constructors = OAuthAuthorizationResource.class.getDeclaredConstructors();
            assertEquals(1, constructors.length);
            assertEquals(1, constructors[0].getParameterCount());
            assertEquals(OAuthProviderService.class, constructors[0].getParameterTypes()[0]);
        }

        @Test
        @DisplayName("the AdeptJ @JaxRSResource marker is CLASS retention, the whiteboard reads the manifest")
        void jaxRsResourceMarkerIsNotRuntimeVisible() {
            assertNull(OAuthAuthorizationResource.class.getAnnotation(JaxRSResource.class));
            assertEquals(RetentionPolicy.CLASS, JaxRSResource.class.getAnnotation(Retention.class).value());
        }

        @Test
        @DisplayName("the resource and its constructor are public, SCR and the whiteboard need that")
        void publicResource() {
            assertTrue(Modifier.isPublic(OAuthAuthorizationResource.class.getModifiers()));
            assertTrue(Modifier.isPublic(OAuthAuthorizationResource.class.getDeclaredConstructors()[0]
                    .getModifiers()));
        }

        @Test
        @DisplayName("holds nothing but the logger and the injected service")
        void holdsNoOtherCollaborator() {
            Field[] fields = OAuthAuthorizationResource.class.getDeclaredFields();
            assertEquals(2, fields.length);
            for (Field field : fields) {
                assertTrue(Modifier.isPrivate(field.getModifiers()), field.getName());
            }
            verifyNoInteractions(providerService, provider);
        }
    }
}
