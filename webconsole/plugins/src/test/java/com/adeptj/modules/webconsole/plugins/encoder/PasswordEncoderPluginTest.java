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

package com.adeptj.modules.webconsole.plugins.encoder;

import com.adeptj.modules.commons.crypto.PasswordEncoder;
import jakarta.servlet.Servlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.felix.webconsole.servlet.AbstractServlet;
import org.apache.felix.webconsole.servlet.RequestVariableResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.osgi.service.cm.ConfigurationPlugin;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.apache.commons.lang3.StringUtils.EMPTY;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link PasswordEncoderPlugin}, the Web Console form that encodes a submitted password.
 *
 * <p>The {@code PasswordEncoder} is mocked, so no hashing takes place. The Web Console plumbing the plugin really
 * uses ({@link RequestVariableResolver} and the class loader lookup behind {@code readTemplateFile}) runs for real
 * because it works without a container.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PasswordEncoderPlugin")
class PasswordEncoderPluginTest {

    private static final String SCR_DESCRIPTOR =
            "/OSGI-INF/com.adeptj.modules.webconsole.plugins.encoder.PasswordEncoderPlugin.xml";

    private static final String TEMPLATE = "/templates/encoder.html";

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    private PasswordEncoderPlugin plugin;

    private StringWriter output;

    private PrintWriter writer;

    private RequestVariableResolver resolver;

    @BeforeEach
    void createThePlugin() throws IOException {
        plugin = new PasswordEncoderPlugin(passwordEncoder);
        output = new StringWriter();
        // PrintWriter buffers through an encoder, so the test keeps the handle and flushes before reading.
        writer = new PrintWriter(output);
        when(response.getWriter()).thenReturn(writer);
        resolver = new RequestVariableResolver();
        when(request.getAttribute(RequestVariableResolver.REQUEST_ATTRIBUTE)).thenReturn(resolver);
    }

    /**
     * The exact bytes of the shipped template, which is what {@code renderContent} must print.
     */
    private static String template() throws IOException {
        try (InputStream in = PasswordEncoderPluginTest.class.getResourceAsStream(TEMPLATE)) {
            assertNotNull(in, "missing template on the test classpath: " + TEMPLATE);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Everything the plugin wrote to the response so far.
     */
    private String rendered() {
        writer.flush();
        return output.toString();
    }

    private String renderedGet() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        plugin.renderContent(request, response);
        return rendered();
    }

    @Nested
    @DisplayName("#doPost(HttpServletRequest, HttpServletResponse)")
    class Encoding {

        @Test
        @DisplayName("the submitted password is encoded and published to the form")
        void encodesAndPublishes() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenReturn("$2a$encoded");

            plugin.doPost(request, response);

            assertEquals("hunter2", resolver.get("plainText"));
            assertEquals("$2a$encoded", resolver.get("encodedText"));
        }

        @Test
        @DisplayName("the encoded value is published verbatim, without any prefix")
        void theValueIsPublishedVerbatim() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenReturn("{cpe}looks-like-a-cipher-text");

            plugin.doPost(request, response);

            assertEquals("{cpe}looks-like-a-cipher-text", resolver.get("encodedText"));
        }

        @ParameterizedTest(name = "a [{0}] submission encodes nothing and shows an empty hash")
        @NullAndEmptySource
        void emptySubmissionsAreNotEncoded(String plainText) {
            when(request.getParameter("plainText")).thenReturn(plainText);

            plugin.doPost(request, response);

            assertEquals(EMPTY, resolver.get("encodedText"));
            // The raw submission, null and all, is echoed back into the form.
            assertEquals(plainText, resolver.get("plainText"));
            verify(passwordEncoder, never()).encode(anyString());
        }

        @ParameterizedTest(name = "[{0}] is a real submission, so it is encoded")
        @ValueSource(strings = {" ", "\t", "0", "null", "''"})
        void whitespaceAndOddLookingValuesAreEncoded(String plainText) {
            when(request.getParameter("plainText")).thenReturn(plainText);
            when(passwordEncoder.encode(plainText)).thenReturn("encoded-" + plainText);

            plugin.doPost(request, response);

            assertEquals("encoded-" + plainText, resolver.get("encodedText"));
            verify(passwordEncoder).encode(plainText);
        }

        @Test
        @DisplayName("the password is handed to the encoder exactly once, unmodified")
        void thePasswordIsPassedThroughUnmodified() {
            when(request.getParameter("plainText")).thenReturn("  Secret  ");
            when(passwordEncoder.encode("  Secret  ")).thenReturn("hash");

            plugin.doPost(request, response);

            verify(passwordEncoder, times(1)).encode(eq("  Secret  "));
            assertEquals("hash", resolver.get("encodedText"));
        }

        @Test
        @DisplayName("an encoding failure becomes the text shown in the form instead of a failure")
        void anEncodingFailureBecomesTheDisplayedMessage() {
            IllegalStateException failure = new IllegalStateException("no encoder backing");
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenThrow(failure);

            assertDoesNotThrow(() -> plugin.doPost(request, response));

            assertEquals("Exception while encoding Plain Text: " + failure, resolver.get("encodedText"));
            assertEquals("hunter2", resolver.get("plainText"));
        }

        @Test
        @DisplayName("unlike the crypto plugin the catch is broad, so any Exception is swallowed")
        void anyExceptionIsSwallowed() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenThrow(new IndexOutOfBoundsException("boom"));

            assertDoesNotThrow(() -> plugin.doPost(request, response));

            assertTrue(String.valueOf(resolver.get("encodedText"))
                    .startsWith("Exception while encoding Plain Text: "), String.valueOf(resolver.get("encodedText")));
        }

        @Test
        @DisplayName("an Error is not an Exception, so it still escapes the POST")
        void errorsAreNotCaught() {
            AssertionError failure = new AssertionError("no encoder backing");
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenThrow(failure);

            assertSame(failure, assertThrows(AssertionError.class, () -> plugin.doPost(request, response)));
        }

        @Test
        @DisplayName("an encoder that returns null publishes a null form value, not an empty one")
        void aNullHashIsPublishedAsIs() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenReturn(null);

            plugin.doPost(request, response);

            assertNull(resolver.get("encodedText"));
            assertNull(resolver.resolve("encodedText"));
        }

        @Test
        @DisplayName("the resolver receives exactly the two form attributes")
        void onlyTwoAttributesArePublished() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenReturn("hash");

            plugin.doPost(request, response);

            assertEquals(2, resolver.size());
            assertTrue(resolver.containsKey("plainText"));
            assertTrue(resolver.containsKey("encodedText"));
        }

        @Test
        @DisplayName("the encoded value resolves through the resolver the console uses")
        void theResolverResolvesTheHash() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenReturn("$2a$encoded");

            plugin.doPost(request, response);

            assertEquals("$2a$encoded", resolver.resolve("encodedText"));
        }

        @Test
        @DisplayName("without a resolver the encoding still happens but nothing is published")
        void aMissingResolverIsSurvivable() {
            when(request.getAttribute(RequestVariableResolver.REQUEST_ATTRIBUTE)).thenReturn(null);
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenReturn("hash");

            assertDoesNotThrow(() -> plugin.doPost(request, response));

            verify(passwordEncoder).encode("hunter2");
        }

        @Test
        @DisplayName("the POST never touches the response, the console renders the form afterwards")
        void theResponseIsNotTouched() throws Exception {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenReturn("hash");

            plugin.doPost(request, response);

            verify(response, never()).getWriter();
            verifyNoMoreInteractions(response);
        }

        @Test
        @DisplayName("a POST dispatched through the servlet contract reaches the same code path")
        void theServletDispatchReachesDoPost() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(passwordEncoder.encode("hunter2")).thenReturn("hash");

            plugin.service(request, response);

            assertEquals("hash", resolver.get("encodedText"));
            verify(response, never()).getWriter();
        }

        @ParameterizedTest(name = "a PUT over {0} is refused with {1} by the inherited servlet behaviour")
        @CsvSource({"HTTP/1.1, 405", "HTTP/2.0, 405", "HTTP/1.0, 400"})
        void putIsRefusedByTheInheritedBehaviour(String protocol, int expectedStatus) throws Exception {
            when(request.getMethod()).thenReturn("PUT");
            when(request.getProtocol()).thenReturn(protocol);

            plugin.service(request, response);

            verify(response).sendError(eq(expectedStatus), anyString());
            verifyNoInteractions(passwordEncoder);
        }

        @Test
        @DisplayName("consecutive submissions overwrite each other's result")
        void consecutiveSubmissionsOverwriteTheResult() {
            when(request.getParameter("plainText")).thenReturn("first", "second");
            when(passwordEncoder.encode("first")).thenReturn("hash-one");
            when(passwordEncoder.encode("second")).thenReturn("hash-two");

            plugin.doPost(request, response);
            plugin.doPost(request, response);

            assertEquals("second", resolver.get("plainText"));
            assertEquals("hash-two", resolver.get("encodedText"));
        }
    }

    @Nested
    @DisplayName("#renderContent(HttpServletRequest, HttpServletResponse)")
    class Rendering {

        @Test
        @DisplayName("a GET prints the bundled encoder template unchanged")
        void printsTheBundledTemplate() throws Exception {
            assertEquals(template(), renderedGet());
        }

        @Test
        @DisplayName("the printed template still carries the placeholders the console resolves")
        void thePlaceholdersSurvive() throws Exception {
            String rendered = renderedGet();

            assertTrue(rendered.contains("${plainText}"), rendered.substring(0, Math.min(200, rendered.length())));
            assertTrue(rendered.contains("${encodedText}"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: the encoder page hardcodes the crypto plugin's resource mount")
        void theTemplateDependsOnTheCryptoPlugin() throws Exception {
            String rendered = renderedGet();

            assertTrue(rendered.contains("src=\"/crypto-plugin/lib/clipboard.min.js\""), "scripts: " + rendered);
            assertTrue(rendered.contains("src=\"/crypto-plugin/ui/crypto.js\""), "scripts: " + rendered);
            assertFalse(rendered.contains("/encoder-plugin/"),
                    "this plugin registers no resource mount, so its scripts only exist while CryptoPlugin is active");
        }

        @Test
        @DisplayName("a GET seeds both form values as empty")
        void aGetSeedsEmptyValues() throws Exception {
            renderedGet();

            assertEquals(EMPTY, resolver.get("plainText"));
            assertEquals(EMPTY, resolver.get("encodedText"));
        }

        @Test
        @DisplayName("a GET overwrites whatever the resolver already held")
        void aGetOverwritesExistingValues() throws Exception {
            resolver.put("plainText", "stale");
            resolver.put("encodedText", "stale-hash");

            renderedGet();

            assertEquals(EMPTY, resolver.get("plainText"));
            assertEquals(EMPTY, resolver.get("encodedText"));
        }

        @Test
        @DisplayName("a POST renders the form without resetting the just computed values")
        void aPostDoesNotSeedValues() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            resolver.put("plainText", "hunter2");
            resolver.put("encodedText", "$2a$encoded");

            plugin.renderContent(request, response);

            assertEquals("hunter2", resolver.get("plainText"));
            assertEquals("$2a$encoded", resolver.get("encodedText"));
            assertEquals(template(), rendered());
        }

        @Test
        @DisplayName("the seeding depends only on the request method, whatever the console calls it")
        void onlyTheGetMethodSeeds() throws Exception {
            when(request.getMethod()).thenReturn("post");

            plugin.renderContent(request, response);

            assertNull(resolver.get("plainText"));
            assertNull(resolver.get("encodedText"));
        }

        @Test
        @DisplayName("a null request method is treated as not-a-GET and renders anyway")
        void aNullMethodStillRenders() throws Exception {
            when(request.getMethod()).thenReturn(null);

            assertDoesNotThrow(() -> plugin.renderContent(request, response));

            assertEquals(template(), rendered());
            assertNull(resolver.get("plainText"));
        }

        @Test
        @DisplayName("a missing resolver does not break rendering")
        void aMissingResolverDoesNotBreakRendering() throws Exception {
            when(request.getAttribute(RequestVariableResolver.REQUEST_ATTRIBUTE)).thenReturn(null);
            when(request.getMethod()).thenReturn("GET");

            assertDoesNotThrow(() -> plugin.renderContent(request, response));

            assertEquals(template(), rendered());
        }

        @Test
        @DisplayName("the template is written once and the response is never otherwise touched")
        void theResponseIsOnlyWrittenTo() throws Exception {
            renderedGet();

            verify(response).getWriter();
            verifyNoMoreInteractions(response);
        }

        @Test
        @DisplayName("rendering never consults the encoder")
        void renderingNeverEncodes() throws Exception {
            renderedGet();

            verifyNoInteractions(passwordEncoder);
        }
    }

    @Nested
    @DisplayName("plugin metadata")
    class Metadata {

        @Test
        @DisplayName("the plugin identifies itself with the label, title and id the console needs")
        void declaresItsIdentity() {
            assertEquals("encoder", PasswordEncoderPlugin.PLUGIN_LABEL_VALUE);
            assertEquals("Password Encoder", PasswordEncoderPlugin.PLUGIN_TITLE_VALUE);
            assertEquals("adeptj-password-encoder-plugin", PasswordEncoderPlugin.PLUGIN_ID);
        }

        @Test
        @DisplayName("it is a Web Console servlet but not a ConfigurationPlugin")
        void isOnlyAServlet() {
            assertInstanceOf(AbstractServlet.class, plugin);
            assertInstanceOf(Servlet.class, plugin);
            assertFalse(ConfigurationPlugin.class.isAssignableFrom(PasswordEncoderPlugin.class),
                    "this plugin neither encrypts nor decrypts");
        }

        @Test
        @DisplayName("the PasswordEncoder is injected through the constructor, so it can never be null later")
        void theServiceIsConstructorInjected() throws Exception {
            var constructor = PasswordEncoderPlugin.class.getDeclaredConstructor(PasswordEncoder.class);

            assertTrue(Modifier.isPublic(constructor.getModifiers()));
            assertEquals(1, constructor.getParameterCount());
            assertInstanceOf(PasswordEncoderPlugin.class, constructor.newInstance(mock(PasswordEncoder.class)));
        }

        @Test
        @DisplayName("the encoder reference is the only instance state")
        void theEncoderIsTheOnlyInstanceField() {
            List<String> instanceFields = Arrays.stream(PasswordEncoderPlugin.class.getDeclaredFields())
                    .filter(field -> !Modifier.isStatic(field.getModifiers()))
                    .map(Field::getName)
                    .sorted()
                    .toList();

            assertEquals(List.of("passwordEncoder"), instanceFields);
        }

        @Test
        @DisplayName("everything else the plugin declares is a static constant")
        void theRestAreConstants() {
            List<String> constants = Arrays.stream(PasswordEncoderPlugin.class.getDeclaredFields())
                    .filter(field -> Modifier.isStatic(field.getModifiers()))
                    .map(Field::getName)
                    .sorted()
                    .toList();

            assertEquals(List.of("ENCODER_HTML_LOCATION", "GET", "KEY_ENCODED_TEXT", "KEY_PLAIN_TEXT", "LOGGER",
                    "PLUGIN_ID", "PLUGIN_LABEL_VALUE", "PLUGIN_TITLE_VALUE"), constants);
        }

        @Test
        @DisplayName("it handles rendering and posting, and no other HTTP verb")
        void declaresOnlyTheTwoHandlers() {
            List<String> declared = Arrays.stream(PasswordEncoderPlugin.class.getDeclaredMethods())
                    .map(Method::getName)
                    .filter(name -> !name.startsWith("lambda$") && !name.startsWith("access$"))
                    .toList();

            assertTrue(declared.containsAll(List.of("renderContent", "doPost", "populateVariableResolver")),
                    String.valueOf(declared));
            assertFalse(declared.contains("doGet"), String.valueOf(declared));
            assertFalse(declared.contains("doPut"), String.valueOf(declared));
            assertFalse(declared.contains("doDelete"), String.valueOf(declared));
            assertFalse(declared.contains("service"), String.valueOf(declared));
        }
    }

    @Nested
    @DisplayName("SCR descriptor")
    class Descriptor {

        private Document descriptor;

        @BeforeEach
        void readTheGeneratedDescriptor() throws Exception {
            try (InputStream in = PasswordEncoderPluginTest.class.getResourceAsStream(SCR_DESCRIPTOR)) {
                assertNotNull(in, "missing OSGI-INF descriptor on the test classpath: " + SCR_DESCRIPTOR);
                descriptor = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                        .parse(new ByteArrayInputStream(in.readAllBytes()));
            }
        }

        @Test
        @DisplayName("the Web Console label and title match the constants")
        void publishesTheWebConsoleProperties() {
            assertEquals(PasswordEncoderPlugin.PLUGIN_LABEL_VALUE, property("felix.webconsole.label"));
            assertEquals(PasswordEncoderPlugin.PLUGIN_TITLE_VALUE, property("felix.webconsole.title"));
        }

        @Test
        @DisplayName("the configuration plugin id is published for the console to find")
        void publishesTheConfigurationPluginId() {
            assertEquals(PasswordEncoderPlugin.PLUGIN_ID, property("config.plugin.id"));
        }

        @Test
        @DisplayName("it provides the Servlet service only")
        void providesTheServletServiceOnly() {
            NodeList provides = descriptor.getElementsByTagName("provide");

            assertEquals(1, provides.getLength());
            assertEquals("jakarta.servlet.Servlet", attribute(provides.item(0), "interface"));
        }

        @Test
        @DisplayName("the PasswordEncoder is wired as the first constructor parameter")
        void wiresThePasswordEncoderAsAConstructorReference() {
            Node reference = descriptor.getElementsByTagName("reference").item(0);

            assertEquals("com.adeptj.modules.commons.crypto.PasswordEncoder", attribute(reference, "interface"));
            assertEquals("0", attribute(reference, "parameter"));
            assertEquals("passwordEncoder", attribute(reference, "name"));
        }

        @Test
        @DisplayName("the component is implemented by this class")
        void namesTheImplementationClass() {
            assertEquals("com.adeptj.modules.webconsole.plugins.encoder.PasswordEncoderPlugin",
                    attribute(descriptor.getElementsByTagName("implementation").item(0), "class"));
        }

        @Test
        @DisplayName("it registers no static resources and no configuration plugin ranking of its own")
        void mountsNoStaticResources() {
            assertFalse(hasProperty("osgi.http.whiteboard.resource.pattern"),
                    "the encoder has no static resources of its own to serve");
            assertFalse(hasProperty("service.cmRanking"));
        }

        private boolean hasProperty(String name) {
            NodeList properties = descriptor.getElementsByTagName("property");
            for (int i = 0; i < properties.getLength(); i++) {
                if (name.equals(((Element) properties.item(i)).getAttribute("name"))) {
                    return true;
                }
            }
            return false;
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
            throw new AssertionError("no property " + name + " published");
        }
    }

    private static String attribute(Node node, String name) {
        return node.getAttributes().getNamedItem(name).getNodeValue();
    }
}
