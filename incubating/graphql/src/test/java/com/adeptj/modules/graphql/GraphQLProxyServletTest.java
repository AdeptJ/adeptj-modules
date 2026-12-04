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

package com.adeptj.modules.graphql;

import graphql.kickstart.servlet.HttpRequestHandler;
import jakarta.servlet.Servlet;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link GraphQLProxyServlet}, the whiteboard servlet that fronts the GraphQL servlet.
 *
 * <p>The class is a method filter plus a delegation, so the tests pin down exactly which HTTP methods reach the
 * wrapped servlet and which are answered with a 400. No container and no network: request, response and delegate
 * are all mocks.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("GraphQLProxyServlet")
class GraphQLProxyServletTest {

    private static final String SCR_DESCRIPTOR = "/OSGI-INF/com.adeptj.modules.graphql.GraphQLProxyServlet.xml";

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private HttpServlet graphqlServlet;

    private GraphQLProxyServlet servlet;

    @BeforeEach
    void wireTheProxy() {
        servlet = new GraphQLProxyServlet();
        servlet.setGraphqlServlet(graphqlServlet);
    }

    @Nested
    @DisplayName("#service(HttpServletRequest, HttpServletResponse)")
    class Service {

        @ParameterizedTest(name = "{0} is forwarded to the GraphQL servlet")
        @ValueSource(strings = {"GET", "POST"})
        void allowedMethodsAreForwarded(String method) throws Exception {
            when(request.getMethod()).thenReturn(method);

            servlet.service(request, response);

            verify(graphqlServlet).service(request, response);
            verify(response, never()).setStatus(anyInt());
        }

        @ParameterizedTest(name = "{0} is forwarded verbatim, the same objects on both sides")
        @ValueSource(strings = {"GET", "POST"})
        void theVerySameObjectsAreForwarded(String method) throws Exception {
            when(request.getMethod()).thenReturn(method);

            servlet.service(request, response);

            verify(graphqlServlet).service(same(request), same(response));
        }

        @Test
        @DisplayName("the delegate is entered exactly once per request")
        void theDelegateIsEnteredOnce() throws Exception {
            when(request.getMethod()).thenReturn("POST");

            servlet.service(request, response);

            verify(graphqlServlet, times(1)).service(request, response);
            verifyNoMoreInteractions(graphqlServlet);
        }

        @Test
        @DisplayName("a ServletException from the delegate propagates unchanged")
        void aServletExceptionPropagates() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            ServletException failure = new ServletException("graphql engine down");
            doThrow(failure).when(graphqlServlet).service(request, response);

            assertSame(failure, assertThrows(ServletException.class, () -> servlet.service(request, response)));
            verify(response, never()).setStatus(anyInt());
        }

        @Test
        @DisplayName("an IOException from the delegate propagates unchanged")
        void anIOExceptionPropagates() throws Exception {
            when(request.getMethod()).thenReturn("GET");
            IOException failure = new IOException("client went away");
            doThrow(failure).when(graphqlServlet).service(request, response);

            assertSame(failure, assertThrows(IOException.class, () -> servlet.service(request, response)));
            verify(response, never()).setStatus(anyInt());
        }

        @ParameterizedTest(name = "a null or empty method is rejected with a 400")
        @NullAndEmptySource
        void aNullOrEmptyMethodIsRejected(String method) throws Exception {
            when(request.getMethod()).thenReturn(method);

            servlet.service(request, response);

            verify(response).setStatus(HttpServletResponse.SC_BAD_REQUEST);
            verifyNoInteractions(graphqlServlet);
        }

        @ParameterizedTest(name = "{0} gets a 400 and never reaches the GraphQL servlet")
        @ValueSource(strings = {"PUT", "DELETE", "HEAD", "OPTIONS", "PATCH", "TRACE", "CONNECT",
                "get", "post", "Get", "PoSt", "POSTX", "GETTING"})
        void otherMethodsAreRejected(String method) throws Exception {
            when(request.getMethod()).thenReturn(method);

            servlet.service(request, response);

            verify(response).setStatus(HttpRequestHandler.STATUS_BAD_REQUEST);
            verifyNoInteractions(graphqlServlet);
        }

        @Test
        @DisplayName("the rejected status is the 400 of the kickstart handler contract")
        void theRejectedStatusIsTheKickstartConstant() {
            assertEquals(400, HttpRequestHandler.STATUS_BAD_REQUEST);
            assertEquals(HttpServletResponse.SC_BAD_REQUEST, HttpRequestHandler.STATUS_BAD_REQUEST);
        }

        @Test
        @DisplayName("the proxy touches nothing else on the response when rejecting")
        void rejectingOnlySetsTheStatus() throws Exception {
            when(request.getMethod()).thenReturn("DELETE");

            servlet.service(request, response);

            verify(response).setStatus(400);
            verifyNoMoreInteractions(response);
        }

        @Test
        @DisplayName("the request method is the only thing the proxy reads from the request")
        void onlyTheMethodIsRead() throws Exception {
            when(request.getMethod()).thenReturn("DELETE");

            servlet.service(request, response);

            verify(request).getMethod();
            verifyNoMoreInteractions(request);
        }

        @Test
        @DisplayName("nothing is written to the response before a GET is delegated")
        void theResponseIsUntouchedBeforeDelegation() throws Exception {
            when(request.getMethod()).thenReturn("GET");

            servlet.service(request, response);

            verifyNoInteractions(response);
        }

        @Test
        @DisplayName("consecutive requests are dispatched one by one")
        void consecutiveRequestsAreIndependent() throws Exception {
            when(request.getMethod()).thenReturn("GET", "PUT", "POST");

            servlet.service(request, response);
            servlet.service(request, response);
            servlet.service(request, response);

            verify(graphqlServlet, times(2)).service(request, response);
            verify(response, times(1)).setStatus(400);
        }
    }

    @Nested
    @DisplayName("delegate wiring")
    class Wiring {

        @Test
        @DisplayName("the setter stores the delegate that later serves the requests")
        void theSetterStoresTheDelegate() throws Exception {
            HttpServlet replacement = mock(HttpServlet.class);
            when(request.getMethod()).thenReturn("POST");

            servlet.setGraphqlServlet(replacement);
            servlet.service(request, response);

            verify(replacement).service(request, response);
            verifyNoInteractions(graphqlServlet);
        }

        @Test
        @DisplayName("a second bind replaces the previous delegate, it is never chained")
        void rebindingReplacesTheDelegate() throws Exception {
            HttpServlet replacement = mock(HttpServlet.class);
            when(request.getMethod()).thenReturn("GET");

            servlet.setGraphqlServlet(replacement);
            servlet.service(request, response);

            verify(replacement).service(request, response);
            verify(graphqlServlet, never()).service(request, response);
        }

        @Test
        @DisplayName("SUSPECTED BUG: without a delegate the proxy dies with a NullPointerException, not a 503")
        void anUnwiredProxyThrowsNullPointerException() throws Exception {
            GraphQLProxyServlet unwired = new GraphQLProxyServlet();
            when(request.getMethod()).thenReturn("GET");

            assertThrows(NullPointerException.class, () -> unwired.service(request, response));
        }

        @Test
        @DisplayName("unsetting the delegate takes the proxy out of service immediately")
        void unsettingTakesTheProxyOutOfService() throws Exception {
            servlet.setGraphqlServlet(null);
            when(request.getMethod()).thenReturn("POST");

            assertThrows(NullPointerException.class, () -> servlet.service(request, response));
        }

        @Test
        @DisplayName("a rejected method never needs a delegate, so it works even when unwired")
        void rejectionDoesNotNeedADelegate() throws Exception {
            GraphQLProxyServlet unwired = new GraphQLProxyServlet();
            when(request.getMethod()).thenReturn("PUT");

            unwired.service(request, response);

            verify(response).setStatus(400);
        }

        @Test
        @DisplayName("binding the same delegate twice is harmless")
        void bindingTwiceIsHarmless() throws Exception {
            when(request.getMethod()).thenReturn("GET");

            servlet.setGraphqlServlet(graphqlServlet);
            servlet.service(request, response);

            verify(graphqlServlet, times(1)).service(request, response);
        }

        @Test
        @DisplayName("the setter is public so SCR can call it, and it accepts the abstract servlet type")
        void theSetterIsPublic() throws Exception {
            Method setter = GraphQLProxyServlet.class.getMethod("setGraphqlServlet", HttpServlet.class);

            assertTrue(Modifier.isPublic(setter.getModifiers()));
            assertEquals(void.class, setter.getReturnType());
            assertEquals(1, setter.getParameterCount());
        }
    }

    @Nested
    @DisplayName("servlet contract")
    class Contract {

        @Test
        @DisplayName("it is an HttpServlet and therefore a Servlet")
        void isAnHttpServlet() {
            assertInstanceOf(HttpServlet.class, servlet);
            assertInstanceOf(Servlet.class, servlet);
        }

        @Test
        @DisplayName("the Servlet spec needs a public type with a public no-arg constructor")
        void isInstantiableByAContainer() throws Exception {
            assertTrue(Modifier.isPublic(GraphQLProxyServlet.class.getModifiers()));

            var constructor = GraphQLProxyServlet.class.getDeclaredConstructor();

            assertTrue(Modifier.isPublic(constructor.getModifiers()));
            assertInstanceOf(GraphQLProxyServlet.class, constructor.newInstance());
        }

        @Test
        @DisplayName("the filtering happens in service(), so no verb ever reaches doGet or doPost")
        void itOverridesServiceRatherThanTheVerbs() throws Exception {
            assertNotNull(GraphQLProxyServlet.class.getDeclaredMethod("service",
                    HttpServletRequest.class, HttpServletResponse.class));

            List<String> declared = new ArrayList<>();
            for (Method method : GraphQLProxyServlet.class.getDeclaredMethods()) {
                declared.add(method.getName());
            }

            assertFalse(declared.contains("doGet"), "unexpected " + declared);
            assertFalse(declared.contains("doPost"), "unexpected " + declared);
            assertTrue(declared.containsAll(List.of("service", "setGraphqlServlet")), String.valueOf(declared));
        }

        @Test
        @DisplayName("init and destroy keep the HttpServlet defaults")
        void lifecycleMethodsAreInherited() {
            assertEquals(0, Arrays.stream(GraphQLProxyServlet.class.getDeclaredMethods())
                    .filter(method -> method.getName().equals("init") || method.getName().equals("destroy"))
                    .count());
        }

        @Test
        @DisplayName("the only state is the delegate reference")
        void itHasASingleField() {
            assertEquals(1, GraphQLProxyServlet.class.getDeclaredFields().length);
            assertEquals("graphqlServlet", GraphQLProxyServlet.class.getDeclaredFields()[0].getName());
        }

        @Test
        @DisplayName("SUSPECTED BUG: the delegate field is not volatile, so a rebinding may stay invisible")
        void theDelegateFieldIsNotVolatile() {
            assertFalse(Modifier.isVolatile(GraphQLProxyServlet.class.getDeclaredFields()[0].getModifiers()));
        }
    }

    @Nested
    @DisplayName("SCR descriptor")
    class Descriptor {

        private Document descriptor;

        @BeforeEach
        void readTheGeneratedDescriptor() throws Exception {
            try (InputStream in = GraphQLProxyServletTest.class.getResourceAsStream(SCR_DESCRIPTOR)) {
                assertNotNull(in, "missing OSGI-INF descriptor on the test classpath: " + SCR_DESCRIPTOR);
                descriptor = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                        .parse(new ByteArrayInputStream(in.readAllBytes()));
            }
        }

        @Test
        @DisplayName("the component is implemented by this servlet")
        void namesTheImplementationClass() {
            assertEquals("com.adeptj.modules.graphql.GraphQLProxyServlet",
                    attribute(descriptor.getElementsByTagName("implementation").item(0), "class"));
        }

        @Test
        @DisplayName("it registers itself as a Servlet service")
        void providesTheServletService() {
            assertEquals("jakarta.servlet.Servlet",
                    attribute(descriptor.getElementsByTagName("provide").item(0), "interface"));
        }

        @Test
        @DisplayName("the whiteboard mounts it under /graphql/*")
        void mountsItUnderTheGraphqlPattern() {
            assertEquals("/graphql/*", property("osgi.http.whiteboard.servlet.pattern"));
        }

        @Test
        @DisplayName("the whiteboard gives it a human readable servlet name")
        void namesTheServlet() {
            assertEquals("AdeptJ GraphQL Proxy Servlet", property("osgi.http.whiteboard.servlet.name"));
        }

        @Test
        @DisplayName("the delegate reference is bound to the servlet with alias /graphql")
        void targetsTheGraphqlAlias() {
            Node reference = descriptor.getElementsByTagName("reference").item(0);

            assertEquals("(alias=/graphql)", attribute(reference, "target"));
            assertEquals("jakarta.servlet.http.HttpServlet", attribute(reference, "interface"));
            assertEquals("setGraphqlServlet", attribute(reference, "bind"));
        }

        private String property(String name) {
            NodeList properties = descriptor.getElementsByTagName("property");
            for (int i = 0; i < properties.getLength(); i++) {
                Element property = (Element) properties.item(i);
                if (name.equals(property.getAttribute("name"))) {
                    return property.hasAttribute("value") ? property.getAttribute("value")
                            : property.getTextContent();
                }
            }
            throw new AssertionError("no property " + name + " among " + properties.getLength() + " properties");
        }

        private String attribute(Node node, String name) {
            return node.getAttributes().getNamedItem(name).getNodeValue();
        }
    }
}
