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

package com.adeptj.modules.security.core.internal;

import com.adeptj.modules.security.core.credential.BearerTokenCredential;
import com.adeptj.modules.security.core.credential.Credential;
import com.adeptj.modules.security.core.credential.CredentialResolver;
import com.adeptj.modules.security.core.credential.UsernamePasswordCredential;
import com.adeptj.modules.security.core.identitystore.CredentialValidationOutcome;
import com.adeptj.modules.security.core.identitystore.IdentityStore;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Method;

import static com.adeptj.modules.security.core.SecurityConstants.ATTRIBUTE_TOKEN_CREDENTIAL;
import static com.adeptj.modules.security.core.identitystore.CredentialValidationOutcome.INVALID_OUTCOME;
import static com.adeptj.modules.security.core.identitystore.CredentialValidationOutcome.NOT_VALIDATED_OUTCOME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AuthenticatorImpl}.
 *
 * <p>The OSGi wiring is bypassed by calling the {@code @Activate} constructor with a mocked
 * {@link CredentialResolver} and a mocked metatype annotation, and the identity stores are attached
 * through the SCR bind/unbind callbacks. No framework, no servlet container and no socket.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AuthenticatorImpl")
class AuthenticatorImplTest {

    private static final String[] DISABLED_PATHS = {"/public", "/health"};

    @Mock
    private CredentialResolver credentialResolver;

    @Mock
    private AuthenticatorConfig config;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private Credential credential;

    private AuthenticatorImpl activate(boolean securityDisabled, String... securityDisabledPaths) {
        when(config.disable_security()).thenReturn(securityDisabled);
        when(config.security_disabled_paths()).thenReturn(securityDisabledPaths);
        return new AuthenticatorImpl(credentialResolver, config);
    }

    @Nested
    @DisplayName("#handleSecurity(HttpServletRequest)")
    class HandleSecurity {

        @Test
        @DisplayName("security disabled globally allows everything without looking at the request")
        void securityDisabledAllowsEverything() {
            AuthenticatorImpl authenticator = activate(true, DISABLED_PATHS);
            assertTrue(authenticator.handleSecurity(request));
            verifyNoInteractions(request, credentialResolver);
        }

        @ParameterizedTest(name = "disable_security={0} uri={1} -> {2}")
        @CsvSource(delimiter = '|', value = {
                // disable_security | request uri        | decision
                "true|/admin|ALLOW",
                "true|/public|ALLOW",
                "true|/anything-at-all|ALLOW",
                "false|/public|ALLOW",
                "false|/health|ALLOW",
                "false|/public/|DENY",
                "false|/Public|DENY",
                "false|/PUBLIC|DENY",
                "false|/public/sub|DENY",
                "false|/healthz|DENY",
                "false|/health/../admin|DENY",
                "false|/public;x=1|DENY",
                "false|/admin|DENY",
                "false|/other|DENY"
        })
        @DisplayName("config guard: security is off, or the URI is exactly one of the disabled paths")
        void configurationGuard(boolean securityDisabled, String uri, String expected) {
            AuthenticatorImpl authenticator = activate(securityDisabled, DISABLED_PATHS);
            lenient().when(request.getRequestURI()).thenReturn(uri);
            lenient().when(credentialResolver.resolve(request)).thenReturn(null);

            assertEquals("ALLOW".equals(expected), authenticator.handleSecurity(request), uri);
            // nothing that passes (or fails) here ever publishes a token
            verify(request, never()).setAttribute(anyString(), any());
        }

        @ParameterizedTest(name = "credential {0} on the guarded uri /admin -> {1}")
        @CsvSource(delimiter = '|', value = {
                // resolver result      | decision
                "BEARER|ALLOW",
                "USERPASS|DENY",
                "CREDENTIAL|DENY",
                "NONE|DENY"
        })
        @DisplayName("credential guard: only a bearer credential passes and it is published as an attribute")
        void credentialGuard(String credentialKind, String expected) {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            Credential resolved = credentialOf(credentialKind);
            lenient().when(request.getRequestURI()).thenReturn("/admin");
            lenient().when(credentialResolver.resolve(request)).thenReturn(resolved);

            assertEquals("ALLOW".equals(expected), authenticator.handleSecurity(request), credentialKind);

            if (resolved instanceof BearerTokenCredential) {
                verify(request).setAttribute(ATTRIBUTE_TOKEN_CREDENTIAL, resolved);
            } else {
                verify(request, never()).setAttribute(anyString(), any());
            }
        }

        @Test
        @DisplayName("a request allowed by configuration never reaches the credential resolver")
        void configurationAllowSkipsTheResolver() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(request.getRequestURI()).thenReturn("/public");

            assertTrue(authenticator.handleSecurity(request));
            verifyNoInteractions(credentialResolver);
        }

        @Test
        @DisplayName("a bearer credential is published on the request under the .token attribute")
        void bearerCredentialIsPublishedAsRequestAttribute() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            BearerTokenCredential bearer = mock(BearerTokenCredential.class);
            when(request.getRequestURI()).thenReturn("/api/data");
            when(credentialResolver.resolve(request)).thenReturn(bearer);

            assertTrue(authenticator.handleSecurity(request));

            verify(request).setAttribute(ATTRIBUTE_TOKEN_CREDENTIAL, bearer);
        }

        @Test
        @DisplayName("a null request URI never matches a disabled path and does not blow up")
        void nullRequestUriIsNotADisabledPath() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(request.getRequestURI()).thenReturn(null);
            when(credentialResolver.resolve(request)).thenReturn(null);

            assertFalse(authenticator.handleSecurity(request));
        }

        @Test
        @DisplayName("an empty disabled-path list guards every single URI")
        void emptyDisabledPathsList() {
            AuthenticatorImpl authenticator = activate(false);
            when(request.getRequestURI()).thenReturn("/public");
            when(credentialResolver.resolve(request)).thenReturn(null);

            assertFalse(authenticator.handleSecurity(request));
        }

        @Test
        @DisplayName("the configured paths are copied, mutating the config array afterwards has no effect")
        void configuredPathsAreACopyOfTheArray() {
            String[] paths = {"/public", "/health"};
            when(config.disable_security()).thenReturn(false);
            when(config.security_disabled_paths()).thenReturn(paths);
            AuthenticatorImpl authenticator = new AuthenticatorImpl(credentialResolver, config);

            paths[0] = "/changed";

            when(request.getRequestURI()).thenReturn("/public");
            assertTrue(authenticator.handleSecurity(request), "/public must still be disabled");
            verifyNoInteractions(credentialResolver);
        }

        @Test
        @DisplayName("a null security_disabled_paths fails activation with NullPointerException")
        void nullPathsFailActivation() {
            when(config.disable_security()).thenReturn(false);
            when(config.security_disabled_paths()).thenReturn(null);
            assertThrows(NullPointerException.class,
                    () -> new AuthenticatorImpl(credentialResolver, config));
        }
    }

    @Nested
    @DisplayName("#finishSecurity(HttpServletRequest)")
    class FinishSecurity {

        @Test
        @DisplayName("removes the .token attribute")
        void removesTheTokenAttribute() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            authenticator.finishSecurity(request);
            verify(request).removeAttribute(ATTRIBUTE_TOKEN_CREDENTIAL);
        }

        @Test
        @DisplayName("is safe to call even when no token was ever set")
        void tolerateMissingAttribute() {
            AuthenticatorImpl authenticator = activate(true);
            authenticator.finishSecurity(request);
            authenticator.finishSecurity(request);
            verify(request, times(2)).removeAttribute(ATTRIBUTE_TOKEN_CREDENTIAL);
        }
    }

    @Nested
    @DisplayName("#login(HttpServletRequest, HttpServletResponse)")
    class Login {

        @Test
        @DisplayName("no credential at all short circuits to the shared NOT_VALIDATED outcome")
        void noCredential() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(null);
            IdentityStore store = store(0, true, null);
            authenticator.bindIdentityStore(store);

            assertSame(NOT_VALIDATED_OUTCOME, authenticator.login(request, response));

            verify(credentialResolver).resolve(request);
            verify(store, never()).canValidate(any());
            verify(credential, never()).clear();
        }

        @Test
        @DisplayName("no identity store bound at all means the credential can never be validated")
        void noStoresBound() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);

            assertSame(INVALID_OUTCOME, authenticator.login(request, response));

            verify(credential).clear();
        }

        @Test
        @DisplayName("the first willing store wins and its outcome is returned untouched")
        void willingStoreWins() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            CredentialValidationOutcome valid =
                    new CredentialValidationOutcome(CredentialValidationOutcome.Outcome.VALID, "store");
            IdentityStore store = store(0, true, valid);
            authenticator.bindIdentityStore(store);

            assertSame(valid, authenticator.login(request, response));

            verify(store).canValidate(credential);
            verify(store).validate(credential);
            verify(credential).clear();
        }

        @Test
        @DisplayName("no store can validate the credential type, so the shared INVALID outcome is returned")
        void nobodyCanValidate() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore first = store(0, false, null);
            IdentityStore second = store(0, false, null);
            authenticator.bindIdentityStore(first);
            authenticator.bindIdentityStore(second);

            assertSame(INVALID_OUTCOME, authenticator.login(request, response));

            verify(first).canValidate(credential);
            verify(second).canValidate(credential);
            verify(first, never()).validate(any());
            verify(second, never()).validate(any());
            verify(credential).clear();
        }

        @Test
        @DisplayName("SUSPECTED BUG: a store that hands back a null outcome crashes login with a raw NPE")
        void nullOutcomeFromStore() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            authenticator.bindIdentityStore(store(0, true, null));

            assertThrows(NullPointerException.class, () -> authenticator.login(request, response));

            verify(credential, never()).clear();
        }

        @Test
        @DisplayName("SUSPECTED BUG: a failing store propagates the exception and skips credential.clear()")
        void storeThrowsAndTheSecretSurvives() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore store = mock(IdentityStore.class);
            when(store.canValidate(credential)).thenReturn(true);
            when(store.validate(credential)).thenThrow(new IllegalStateException("identity store down"));
            authenticator.bindIdentityStore(store);

            assertThrows(IllegalStateException.class, () -> authenticator.login(request, response));

            verify(credential, never()).clear();
        }

        @Test
        @DisplayName("a store whose canValidate throws propagates it")
        void canValidateThrows() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore store = mock(IdentityStore.class);
            when(store.canValidate(credential)).thenThrow(new IllegalArgumentException("unsupported type"));
            authenticator.bindIdentityStore(store);

            assertThrows(IllegalArgumentException.class, () -> authenticator.login(request, response));
            verify(credential, never()).clear();
        }

        @Test
        @DisplayName("stores are consulted highest priority first and the chain stops at the first match")
        void priorityOrder() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore low = store(1, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "low"));
            IdentityStore high = store(10, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "high"));
            IdentityStore middle = store(5, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "middle"));
            authenticator.bindIdentityStore(low);
            authenticator.bindIdentityStore(high);
            authenticator.bindIdentityStore(middle);

            CredentialValidationOutcome outcome = authenticator.login(request, response);

            assertEquals("high", outcome.getIdentityStoreId());
            InOrder inOrder = inOrder(high, middle, low);
            inOrder.verify(high).canValidate(credential);
            inOrder.verify(high).validate(credential);
            verify(middle, never()).canValidate(any());
            verify(low, never()).canValidate(any());
        }

        @Test
        @DisplayName("equal priorities keep the bind order, the sort is stable")
        void equalPrioritiesKeepBindOrder() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore first = store(7, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "first"));
            IdentityStore second = store(7, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "second"));
            authenticator.bindIdentityStore(first);
            authenticator.bindIdentityStore(second);

            assertEquals("first", authenticator.login(request, response).getIdentityStoreId());
        }

        @Test
        @DisplayName("a store that refuses lets the next store in priority order decide")
        void refusalFallsThroughToTheNextStore() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore refusing = store(10, false, null);
            IdentityStore accepting = store(5, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "accepting"));
            authenticator.bindIdentityStore(refusing);
            authenticator.bindIdentityStore(accepting);

            assertEquals("accepting", authenticator.login(request, response).getIdentityStoreId());

            InOrder inOrder = inOrder(refusing, accepting);
            inOrder.verify(refusing).canValidate(credential);
            inOrder.verify(accepting).canValidate(credential);
            inOrder.verify(accepting).validate(credential);
            verify(refusing, never()).validate(any());
        }

        @Test
        @DisplayName("negative priorities are consulted after the default zero")
        void negativePriorityIsLast() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore negative = store(-100, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "negative"));
            IdentityStore defaultOne = store(0, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "default"));
            authenticator.bindIdentityStore(negative);
            authenticator.bindIdentityStore(defaultOne);

            assertEquals("default", authenticator.login(request, response).getIdentityStoreId());
            verify(negative, never()).canValidate(any());
        }

        @Test
        @DisplayName("the credential is cleared exactly once on the happy path")
        void credentialIsClearedOnce() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            authenticator.bindIdentityStore(store(0, true, INVALID_OUTCOME));

            authenticator.login(request, response);

            verify(credential, times(1)).clear();
        }

        @Test
        @DisplayName("the response is never touched by login")
        void responseIsUnused() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(null);
            authenticator.login(request, response);
            verifyNoInteractions(response);
        }

        private IdentityStore store(int priority, boolean canValidate, CredentialValidationOutcome outcome) {
            IdentityStore store = mock(IdentityStore.class);
            lenient().when(store.getPriority()).thenReturn(priority);
            lenient().when(store.canValidate(any())).thenReturn(canValidate);
            lenient().when(store.validate(any())).thenReturn(outcome);
            return store;
        }
    }

    @Nested
    @DisplayName("#logout(HttpServletRequest, HttpServletResponse)")
    class Logout {

        @Test
        @DisplayName("is a no-op that logs: nothing is invalidated, no session is touched")
        void doesNothing() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            authenticator.logout(request, response);
            verifyNoInteractions(request, response, credentialResolver);
        }

        @Test
        @DisplayName("is repeatable")
        void repeatable() {
            AuthenticatorImpl authenticator = activate(true);
            authenticator.logout(request, response);
            authenticator.logout(request, response);
            verifyNoInteractions(request, response);
        }
    }

    @Nested
    @DisplayName("OSGi IdentityStore bind/unbind")
    class Binding {

        @Test
        @DisplayName("an unbound store stops being consulted")
        void unbindRemovesTheStore() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore kept = store(0, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "kept"));
            IdentityStore removed = store(10, true, new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, "removed"));
            authenticator.bindIdentityStore(kept);
            authenticator.bindIdentityStore(removed);

            authenticator.unbindIdentityStore(removed);

            assertEquals("kept", authenticator.login(request, response).getIdentityStoreId());
            verify(removed, never()).canValidate(any());
        }

        @Test
        @DisplayName("unbinding a store that was never bound changes nothing")
        void unbindUnknownStore() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            authenticator.unbindIdentityStore(mock(IdentityStore.class));
            when(credentialResolver.resolve(request)).thenReturn(null);
            assertSame(NOT_VALIDATED_OUTCOME, authenticator.login(request, response));
        }

        @Test
        @DisplayName("unbinding everything leaves login returning the shared INVALID outcome")
        void unbindEverything() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            IdentityStore store = store(0, true, null);
            authenticator.bindIdentityStore(store);
            authenticator.unbindIdentityStore(store);
            when(credentialResolver.resolve(request)).thenReturn(credential);

            assertSame(INVALID_OUTCOME, authenticator.login(request, response));
            verify(store, never()).canValidate(any());
        }

        @Test
        @DisplayName("the same store bound twice is consulted twice, the list does not de-duplicate")
        void duplicateBindingIsConsultedTwice() {
            AuthenticatorImpl authenticator = activate(false, DISABLED_PATHS);
            when(credentialResolver.resolve(request)).thenReturn(credential);
            IdentityStore store = store(0, false, null);
            authenticator.bindIdentityStore(store);
            authenticator.bindIdentityStore(store);

            assertSame(INVALID_OUTCOME, authenticator.login(request, response));

            verify(store, times(2)).canValidate(credential);
        }

        private IdentityStore store(int priority, boolean canValidate, CredentialValidationOutcome outcome) {
            IdentityStore store = mock(IdentityStore.class);
            lenient().when(store.getPriority()).thenReturn(priority);
            lenient().when(store.canValidate(any())).thenReturn(canValidate);
            lenient().when(store.validate(any())).thenReturn(outcome);
            return store;
        }
    }

    @Nested
    @DisplayName("@ObjectClassDefinition defaults")
    class ConfigurationDefaults {

        @Test
        @DisplayName("SUSPECTED BUG: disable_security defaults to true, a freshly installed instance is unsecured")
        void securityIsDisabledByDefault() throws NoSuchMethodException {
            Method method = AuthenticatorConfig.class.getDeclaredMethod("disable_security");
            assertEquals(Boolean.TRUE, method.getDefaultValue());
        }

        @Test
        @DisplayName("security_disabled_paths has no default, so SCR requires it to be configured")
        void disabledPathsHaveNoDefault() throws NoSuchMethodException {
            Method method = AuthenticatorConfig.class.getDeclaredMethod("security_disabled_paths");
            assertNull(method.getDefaultValue());
            assertEquals(String[].class, method.getReturnType());
        }

        @Test
        @DisplayName("is a metatype annotation whose ObjectClassDefinition is CLASS retention")
        void configIsAnAnnotation() {
            assertTrue(AuthenticatorConfig.class.isAnnotation());
            assertNull(AuthenticatorConfig.class.getAnnotation(ObjectClassDefinition.class),
                    "bnd writes the metatype XML, the annotation is not kept for the runtime");
            assertEquals(RetentionPolicy.CLASS,
                    ObjectClassDefinition.class.getAnnotation(Retention.class).value());
        }
    }

    /**
     * The four credential shapes the resolver can hand back.
     */
    private Credential credentialOf(String kind) {
        switch (kind) {
            case "BEARER":
                return mock(BearerTokenCredential.class);
            case "USERPASS":
                return mock(UsernamePasswordCredential.class);
            case "CREDENTIAL":
                return mock(Credential.class);
            default:
                return null;
        }
    }
}
