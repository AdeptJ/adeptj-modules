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

import com.adeptj.modules.security.core.Authenticator;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.Bundle;
import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.servlet.context.ServletContextHelper;
import org.osgi.service.servlet.whiteboard.propertytypes.HttpWhiteboardContext;

import java.io.IOException;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

import static com.adeptj.modules.security.core.SecurityConstants.SERVLET_CONTEXT_NAME;
import static com.adeptj.modules.security.core.SecurityConstants.SERVLET_CONTEXT_PATH;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link SecurityHandler}.
 *
 * <p>The handler is the bridge between the Http Whiteboard and the {@link Authenticator}: the white
 * board calls it for every request that lands in its servlet context. The bundle the
 * {@code ServletContextHelper} superclass keeps for resource lookups comes out of the mocked
 * {@link ComponentContext}, so no OSGi framework is involved.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SecurityHandler")
class SecurityHandlerTest {

    @Mock
    private Authenticator authenticator;

    @Mock
    private ComponentContext context;

    @Mock
    private Bundle usingBundle;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    private SecurityHandler handler() {
        when(context.getUsingBundle()).thenReturn(usingBundle);
        return new SecurityHandler(authenticator, context);
    }

    @Nested
    @DisplayName("#handleSecurity(HttpServletRequest, HttpServletResponse)")
    class HandleSecurity {

        @ParameterizedTest(name = "authenticator says {0} -> whiteboard sees {0}")
        @CsvSource({"true", "false"})
        @DisplayName("the decision of the authenticator is forwarded verbatim")
        void decisionIsForwardedVerbatim(boolean allowed) {
            SecurityHandler handler = handler();
            when(authenticator.handleSecurity(request)).thenReturn(allowed);

            assertEquals(allowed, handler.handleSecurity(request, response));
        }

        @Test
        @DisplayName("the response is never given to the authenticator, only the request is")
        void onlyTheRequestReachesTheAuthenticator() {
            SecurityHandler handler = handler();

            handler.handleSecurity(request, response);

            verify(authenticator).handleSecurity(request);
            verifyNoInteractions(response);
        }

        @Test
        @DisplayName("the whiteboard default (allow everything) is overridden, not extended")
        void superImplementationIsNotConsulted() {
            SecurityHandler handler = handler();
            when(authenticator.handleSecurity(request)).thenReturn(false);

            assertFalse(handler.handleSecurity(request, response),
                    "ServletContextHelper#handleSecurity allows everything by default");
            verifyNoMoreInteractions(authenticator);
        }

        @Test
        @DisplayName("each call is delegated, the answer is never cached")
        void everyCallIsDelegated() {
            SecurityHandler handler = handler();
            when(authenticator.handleSecurity(request)).thenReturn(true, false);

            assertTrue(handler.handleSecurity(request, response));
            assertFalse(handler.handleSecurity(request, response));

            verify(authenticator, times(2)).handleSecurity(request);
        }

        @Test
        @DisplayName("an exception from the authenticator is not swallowed")
        void propagatesAuthenticatorFailures() {
            SecurityHandler handler = handler();
            when(authenticator.handleSecurity(request)).thenThrow(new IllegalStateException("no token"));

            assertThrows(IllegalStateException.class, () -> handler.handleSecurity(request, response));
        }
    }

    @Nested
    @DisplayName("#finishSecurity(HttpServletRequest, HttpServletResponse)")
    class FinishSecurity {

        @Test
        @DisplayName("delegates to the authenticator")
        void delegates() {
            handler().finishSecurity(request, response);
            verify(authenticator).finishSecurity(request);
        }

        @Test
        @DisplayName("is delegated on every call, and never touches the response")
        void delegatesEveryTime() {
            SecurityHandler handler = handler();
            handler.finishSecurity(request, response);
            handler.finishSecurity(request, response);
            verify(authenticator, times(2)).finishSecurity(request);
            verifyNoInteractions(response);
        }

        @Test
        @DisplayName("an exception from the authenticator is not swallowed")
        void propagatesFailures() {
            SecurityHandler handler = handler();
            doThrow(new IllegalStateException("attribute gone")).when(authenticator).finishSecurity(request);

            assertThrows(IllegalStateException.class, () -> handler.finishSecurity(request, response));
        }
    }

    @Nested
    @DisplayName("@Activate constructor")
    class Activation {

        @Test
        @DisplayName("hands the using bundle to the ServletContextHelper superclass")
        void passesTheUsingBundleToTheSuperclass() {
            handler();
            verify(context, times(1)).getUsingBundle();
        }

        @Test
        @DisplayName("a null using bundle is accepted, the superclass does not check it")
        void nullUsingBundleIsAccepted() {
            when(context.getUsingBundle()).thenReturn(null);
            assertDoesNotThrow(() -> new SecurityHandler(authenticator, context));
        }

        @Test
        @DisplayName("a different instance per bundle, the component is BUNDLE scoped")
        void twoInstancesAreIndependent() {
            SecurityHandler first = handler();
            SecurityHandler second = new SecurityHandler(authenticator, mock(ComponentContext.class));
            assertNotSame(first, second);
        }
    }

    @Nested
    @DisplayName("Http Whiteboard registration")
    class WhiteboardRegistration {

        @Test
        @DisplayName("the servlet context name and path come from the security constants")
        void contextNameAndPath() {
            assertEquals("AdeptJSecurityHandler", SERVLET_CONTEXT_NAME);
            assertEquals("/", SERVLET_CONTEXT_PATH);
        }

        @Test
        @DisplayName("the DS and whiteboard annotations are CLASS retention: bnd bakes them into the manifest")
        void annotationsAreNotRuntimeVisible() {
            assertNull(SecurityHandler.class.getAnnotation(HttpWhiteboardContext.class));
            assertNull(SecurityHandler.class.getAnnotation(Component.class));
            assertEquals(RetentionPolicy.CLASS,
                    HttpWhiteboardContext.class.getAnnotation(Retention.class).value());
            assertEquals(RetentionPolicy.CLASS,
                    Component.class.getAnnotation(Retention.class).value());
        }

        @Test
        @DisplayName("the handler is a ServletContextHelper, that is what the whiteboard looks for")
        void isAServletContextHelper() {
            assertTrue(ServletContextHelper.class.isAssignableFrom(SecurityHandler.class));
            assertEquals(ServletContextHelper.class, SecurityHandler.class.getSuperclass());
        }

        @Test
        @DisplayName("the ServletContextHelper base allows everything, the override is load bearing")
        void baseClassAllowsEveryRequest() throws IOException {
            ServletContextHelper plain = new ServletContextHelper() {
            };
            assertTrue(plain.handleSecurity(request, response),
                    "not overriding handleSecurity would leave every request unprotected");
        }
    }
}
