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

package com.adeptj.modules.webconsole.plugins.crypto;

import com.adeptj.modules.commons.crypto.CryptoException;
import com.adeptj.modules.commons.crypto.CryptoService;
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
import org.osgi.framework.ServiceReference;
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
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Dictionary;
import java.util.Hashtable;

import static org.apache.commons.lang3.StringUtils.EMPTY;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
 * Tests for {@link CryptoPlugin}, the Web Console crypto form and the ConfigurationPlugin that decrypts
 * {@code {cpe}}-prefixed configuration values before they reach the consumer.
 *
 * <p>The {@code CryptoService} is mocked, so no AES key and no I/O is involved. The Web Console plumbing that the
 * plugin really uses ({@link RequestVariableResolver} and the class loader lookup behind
 * {@code readTemplateFile}) is exercised with real objects because both work without a container.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("CryptoPlugin")
class CryptoPluginTest {

    private static final String ENCRYPTED = "{cpe}";

    private static final String SCR_DESCRIPTOR =
            "/OSGI-INF/com.adeptj.modules.webconsole.plugins.crypto.CryptoPlugin.xml";

    private static final String TEMPLATE = "/templates/crypto.html";

    @Mock
    private CryptoService cryptoService;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private ServiceReference<?> serviceReference;

    private CryptoPlugin plugin;

    private StringWriter output;

    private RequestVariableResolver resolver;

    private PrintWriter writer;

    @BeforeEach
    void createThePlugin() throws IOException {
        plugin = new CryptoPlugin(cryptoService);
        output = new StringWriter();
        // PrintWriter buffers through an encoder, so the test keeps the handle and flushes before reading.
        writer = new PrintWriter(output);
        when(response.getWriter()).thenReturn(writer);
        resolver = new RequestVariableResolver();
        when(request.getAttribute(RequestVariableResolver.REQUEST_ATTRIBUTE)).thenReturn(resolver);
    }

    private Dictionary<String, Object> properties() {
        return new Hashtable<>();
    }

    private void modify(Dictionary<String, Object> properties) {
        plugin.modifyConfiguration(serviceReference, properties);
    }

    /**
     * The exact bytes of the shipped template, which is what {@code renderContent} must print.
     */
    private static String template() throws IOException {
        try (InputStream in = CryptoPluginTest.class.getResourceAsStream(TEMPLATE)) {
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
    @DisplayName("#modifyConfiguration(ServiceReference, Dictionary)")
    class DecryptingConfigurations {

        @Test
        @DisplayName("a {cpe} prefixed value is replaced by its decryption")
        void decryptsAPrefixedValue() {
            Dictionary<String, Object> properties = properties();
            properties.put("db.password", "{cpe}SECRET");
            when(cryptoService.decrypt("SECRET")).thenReturn("hunter2");

            modify(properties);

            assertEquals("hunter2", properties.get("db.password"));
            verify(cryptoService).decrypt("SECRET");
        }

        @Test
        @DisplayName("an unprefixed value is left alone and the service is never called")
        void leavesUnprefixedValuesAlone() {
            Dictionary<String, Object> properties = properties();
            properties.put("db.password", "plainly");

            modify(properties);

            assertEquals("plainly", properties.get("db.password"));
            verifyNoInteractions(cryptoService);
        }

        @Test
        @DisplayName("a value that merely contains the prefix is not decrypted")
        void thePrefixMustStartTheValue() {
            Dictionary<String, Object> properties = properties();
            properties.put("key", "  {cpe}SECRET");

            modify(properties);

            assertEquals("  {cpe}SECRET", properties.get("key"));
            verifyNoInteractions(cryptoService);
        }

        @Test
        @DisplayName("the prefix match is case sensitive")
        void thePrefixIsCaseSensitive() {
            Dictionary<String, Object> properties = properties();
            properties.put("key", "{CPE}SECRET");

            modify(properties);

            assertEquals("{CPE}SECRET", properties.get("key"));
            verifyNoInteractions(cryptoService);
        }

        @Test
        @DisplayName("the bare prefix carries no payload, so nothing is decrypted")
        void anEmptyPayloadIsNotDecrypted() {
            Dictionary<String, Object> properties = properties();
            properties.put("key", "{cpe}");

            modify(properties);

            assertEquals("{cpe}", properties.get("key"));
            verifyNoInteractions(cryptoService);
        }

        @Test
        @DisplayName("whitespace around the payload is trimmed before decryption")
        void thePayloadIsTrimmed() {
            Dictionary<String, Object> properties = properties();
            properties.put("key", "{cpe}  SECRET  ");
            when(cryptoService.decrypt("SECRET")).thenReturn("hunter2");

            modify(properties);

            assertEquals("hunter2", properties.get("key"));
            verify(cryptoService).decrypt("SECRET");
        }

        @Test
        @DisplayName("SUSPECTED BUG: an empty decryption result is reported as if nothing was encrypted")
        void anEmptyDecryptionIsNotWrittenBack() {
            Dictionary<String, Object> properties = properties();
            properties.put("key", "{cpe}SECRET");
            when(cryptoService.decrypt("SECRET")).thenReturn("");

            modify(properties);

            assertEquals("{cpe}SECRET", properties.get("key"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a failed decryption stores the undecrypted payload, losing the marker")
        void aFailedDecryptionFallsBackToTheBareCipherText() {
            Dictionary<String, Object> properties = properties();
            properties.put("key", "{cpe}SECRET");
            when(cryptoService.decrypt("SECRET")).thenThrow(new CryptoException(new IllegalStateException("no key")));

            modify(properties);

            assertEquals("SECRET", properties.get("key"));
        }

        @Test
        @DisplayName("each prefixed element of a multi value property is decrypted in place")
        void decryptsMultiValueProperties() {
            Dictionary<String, Object> properties = properties();
            String[] values = {"{cpe}A", "untouched", "{cpe}B"};
            properties.put("multi", values);
            when(cryptoService.decrypt("A")).thenReturn("first");
            when(cryptoService.decrypt("B")).thenReturn("second");

            modify(properties);

            assertArrayEquals(new String[]{"first", "untouched", "second"},
                    (String[]) properties.get("multi"));
        }

        @Test
        @DisplayName("the multi value array is mutated in place, the dictionary keeps the same instance")
        void theMultiValueArrayIsMutatedInPlace() {
            Dictionary<String, Object> properties = properties();
            String[] values = {"{cpe}A"};
            properties.put("multi", values);
            when(cryptoService.decrypt("A")).thenReturn("first");

            modify(properties);

            assertSame(values, properties.get("multi"));
        }

        @Test
        @DisplayName("an empty multi value property is ignored")
        void anEmptyMultiValuePropertyIsIgnored() {
            Dictionary<String, Object> properties = properties();
            properties.put("multi", new String[0]);

            modify(properties);

            assertEquals(0, ((String[]) properties.get("multi")).length);
            verifyNoInteractions(cryptoService);
        }

        @ParameterizedTest(name = "a {0} value is not a candidate for decryption")
        @ValueSource(strings = {"Integer", "Long", "Boolean", "int[]", "Object"})
        void nonStringValuesAreIgnored(String kind) {
            Dictionary<String, Object> properties = properties();
            switch (kind) {
                case "Integer" -> properties.put("port", 8080);
                case "Long" -> properties.put("timeout", 30L);
                case "Boolean" -> properties.put("enabled", Boolean.TRUE);
                case "int[]" -> properties.put("ports", new int[]{80, 443});
                default -> properties.put("anything", new Object());
            }

            modify(properties);

            verifyNoInteractions(cryptoService);
        }

        @Test
        @DisplayName("the PID property itself would be decrypted like any other String value")
        void theServicePidIsTreatedLikeAnyOtherValue() {
            Dictionary<String, Object> properties = properties();
            properties.put("service.pid", "{cpe}PID");
            when(cryptoService.decrypt("PID")).thenReturn("com.adeptj.Thing");

            modify(properties);

            assertEquals("com.adeptj.Thing", properties.get("service.pid"));
        }

        @Test
        @DisplayName("the service reference is only used for logging, a null one is accepted")
        void aNullServiceReferenceIsAccepted() {
            Dictionary<String, Object> properties = properties();
            properties.put("key", "{cpe}SECRET");
            when(cryptoService.decrypt("SECRET")).thenReturn("hunter2");

            plugin.modifyConfiguration(null, properties);

            assertEquals("hunter2", properties.get("key"));
        }

        @Test
        @DisplayName("an empty dictionary stays empty and costs no decryption")
        void anEmptyDictionaryStaysEmpty() {
            Dictionary<String, Object> properties = properties();

            modify(properties);

            assertEquals(0, properties.size());
            verifyNoInteractions(cryptoService);
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null dictionary dies with a NullPointerException")
        void aNullDictionaryIsNotHandled() {
            assertThrows(NullPointerException.class, () -> plugin.modifyConfiguration(serviceReference, null));
        }

        @Test
        @DisplayName("the service is asked exactly once per prefixed value")
        void decryptIsCalledOncePerValue() {
            Dictionary<String, Object> properties = properties();
            properties.put("a", "{cpe}A");
            properties.put("b", "{cpe}B");
            properties.put("c", "C");
            when(cryptoService.decrypt(anyString())).thenReturn("plain");

            modify(properties);

            verify(cryptoService, times(2)).decrypt(anyString());
        }
    }

    @Nested
    @DisplayName("#doPost(HttpServletRequest, HttpServletResponse)")
    class Encryption {

        @Test
        @DisplayName("the submitted text is encrypted and published with the marker prefix")
        void encryptsAndPrefixes() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(cryptoService.encrypt("hunter2")).thenReturn("GCMBLOB");

            plugin.doPost(request, response);

            assertEquals("hunter2", resolver.get("plainText"));
            assertEquals(ENCRYPTED + "GCMBLOB", resolver.get("cipherText"));
        }

        @ParameterizedTest(name = "a [{0}] submission encrypts nothing and shows an empty cipher text")
        @NullAndEmptySource
        void emptySubmissionsAreNotEncrypted(String plainText) {
            when(request.getParameter("plainText")).thenReturn(plainText);

            plugin.doPost(request, response);

            assertEquals(EMPTY, resolver.get("cipherText"));
            // The raw submission, null and all, is echoed back into the form.
            assertEquals(plainText, resolver.get("plainText"));
            verify(cryptoService, never()).encrypt(anyString());
        }

        @Test
        @DisplayName("whitespace is a real submission, so it gets encrypted")
        void whitespaceIsEncrypted() {
            when(request.getParameter("plainText")).thenReturn(" ");
            when(cryptoService.encrypt(" ")).thenReturn("SPACE");

            plugin.doPost(request, response);

            verify(cryptoService).encrypt(" ");
            assertEquals(ENCRYPTED + "SPACE", resolver.get("cipherText"));
        }

        @Test
        @DisplayName("a CryptoException becomes the text shown in the form instead of a failure")
        void aCryptoExceptionBecomesTheDisplayedMessage() {
            CryptoException failure = new CryptoException(new IllegalStateException("no key"));
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(cryptoService.encrypt("hunter2")).thenThrow(failure);

            plugin.doPost(request, response);

            assertEquals("Exception while encrypting Plain Text: " + failure, resolver.get("cipherText"));
            assertEquals("hunter2", resolver.get("plainText"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: unlike the encoder plugin, any other runtime failure escapes the POST")
        void anyOtherFailureEscapesThePostHandler() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(cryptoService.encrypt("hunter2")).thenThrow(new IllegalStateException("boom"));

            assertThrows(IllegalStateException.class, () -> plugin.doPost(request, response));
        }

        @Test
        @DisplayName("the resolver receives exactly the two form attributes")
        void onlyTwoAttributesArePublished() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(cryptoService.encrypt("hunter2")).thenReturn("GCMBLOB");

            plugin.doPost(request, response);

            assertEquals(2, resolver.size());
            assertTrue(resolver.containsKey("plainText"));
            assertTrue(resolver.containsKey("cipherText"));
        }

        @Test
        @DisplayName("without a resolver the encryption still happens but nothing is published")
        void aMissingResolverIsSurvivable() {
            when(request.getAttribute(RequestVariableResolver.REQUEST_ATTRIBUTE)).thenReturn(null);
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(cryptoService.encrypt("hunter2")).thenReturn("GCMBLOB");

            assertDoesNotThrow(() -> plugin.doPost(request, response));

            verify(cryptoService).encrypt("hunter2");
        }

        @Test
        @DisplayName("the encrypted value resolves as the marker plus the cipher text")
        void theResolverResolvesTheCipherText() {
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(cryptoService.encrypt("hunter2")).thenReturn("GCMBLOB");

            plugin.doPost(request, response);

            assertEquals("{cpe}GCMBLOB", resolver.resolve("cipherText"));
        }

        @Test
        @DisplayName("a POST dispatched through the servlet contract reaches the same code path")
        void theServletDispatchReachesDoPost() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            when(request.getParameter("plainText")).thenReturn("hunter2");
            when(cryptoService.encrypt("hunter2")).thenReturn("GCMBLOB");

            plugin.service(request, response);

            assertEquals(ENCRYPTED + "GCMBLOB", resolver.get("cipherText"));
            verify(response, never()).setStatus(405);
        }

        @ParameterizedTest(name = "a PUT over {0} is refused with {1} by the inherited servlet behaviour")
        @CsvSource({"HTTP/1.1, 405", "HTTP/2.0, 405", "HTTP/1.0, 400"})
        void putIsRefusedByTheInheritedBehaviour(String protocol, int expectedStatus) throws Exception {
            when(request.getMethod()).thenReturn("PUT");
            when(request.getProtocol()).thenReturn(protocol);

            plugin.service(request, response);

            verify(response).sendError(eq(expectedStatus), anyString());
            verifyNoInteractions(cryptoService);
        }
    }

    @Nested
    @DisplayName("#renderContent(HttpServletRequest, HttpServletResponse)")
    class Rendering {

        @Test
        @DisplayName("a GET prints the bundled crypto template unchanged")
        void printsTheBundledTemplate() throws Exception {
            assertEquals(template(), renderedGet());
        }

        @Test
        @DisplayName("the printed template still carries the placeholders the console resolves")
        void thePlaceholdersSurvive() throws Exception {
            String rendered = renderedGet();

            assertTrue(rendered.contains("${plainText}"), rendered.substring(0, Math.min(200, rendered.length())));
            assertTrue(rendered.contains("${cipherText}"));
        }

        @Test
        @DisplayName("a GET seeds both form values as empty")
        void aGetSeedsEmptyValues() throws Exception {
            renderedGet();

            assertEquals(EMPTY, resolver.get("plainText"));
            assertEquals(EMPTY, resolver.get("cipherText"));
        }

        @Test
        @DisplayName("a GET overwrites whatever the resolver already held")
        void aGetOverwritesExistingValues() throws Exception {
            resolver.put("plainText", "stale");
            resolver.put("cipherText", "stale-cipher");

            renderedGet();

            assertEquals(EMPTY, resolver.get("plainText"));
            assertEquals(EMPTY, resolver.get("cipherText"));
        }

        @Test
        @DisplayName("a POST renders the form without resetting the just computed values")
        void aPostDoesNotSeedValues() throws Exception {
            when(request.getMethod()).thenReturn("POST");
            resolver.put("plainText", "hunter2");
            resolver.put("cipherText", "{cpe}GCMBLOB");

            plugin.renderContent(request, response);

            assertEquals("hunter2", resolver.get("plainText"));
            assertEquals("{cpe}GCMBLOB", resolver.get("cipherText"));
            assertEquals(template(), rendered());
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
    }

    @Nested
    @DisplayName("plugin metadata")
    class Metadata {

        @Test
        @DisplayName("the plugin identifies itself with the label, title and id the console needs")
        void declaresItsIdentity() {
            assertEquals("crypto", CryptoPlugin.PLUGIN_LABEL_VALUE);
            assertEquals("Crypto", CryptoPlugin.PLUGIN_TITLE_VALUE);
            assertEquals("adeptj-crypto-plugin", CryptoPlugin.PLUGIN_ID);
            assertEquals(400, CryptoPlugin.SERVICE_RANKING);
        }

        @Test
        @DisplayName("it is a ConfigurationPlugin and an HttpServlet at the same time")
        void isBothAPluginAndAServlet() {
            assertInstanceOf(ConfigurationPlugin.class, plugin);
            assertInstanceOf(AbstractServlet.class, plugin);
            assertInstanceOf(jakarta.servlet.Servlet.class, plugin);
        }

        @Test
        @DisplayName("the CryptoService is injected through the constructor, so it can never be null later")
        void theServiceIsConstructorInjected() throws Exception {
            var constructor = CryptoPlugin.class.getDeclaredConstructor(CryptoService.class);

            assertTrue(Modifier.isPublic(constructor.getModifiers()));
            assertEquals(1, constructor.getParameterCount());
            assertInstanceOf(CryptoPlugin.class, constructor.newInstance(mock(CryptoService.class)));
        }
    }

    @Nested
    @DisplayName("SCR descriptor")
    class Descriptor {

        private Document descriptor;

        @BeforeEach
        void readTheGeneratedDescriptor() throws Exception {
            try (InputStream in = CryptoPluginTest.class.getResourceAsStream(SCR_DESCRIPTOR)) {
                assertNotNull(in, "missing OSGI-INF descriptor on the test classpath: " + SCR_DESCRIPTOR);
                descriptor = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                        .parse(new ByteArrayInputStream(in.readAllBytes()));
            }
        }

        @Test
        @DisplayName("the Web Console label and title match the constants")
        void publishesTheWebConsoleProperties() {
            assertEquals(CryptoPlugin.PLUGIN_LABEL_VALUE, property("felix.webconsole.label"));
            assertEquals(CryptoPlugin.PLUGIN_TITLE_VALUE, property("felix.webconsole.title"));
        }

        @Test
        @DisplayName("the configuration plugin id and ranking are published for CM")
        void publishesTheConfigurationPluginProperties() {
            assertEquals(CryptoPlugin.PLUGIN_ID, property("config.plugin.id"));
            assertEquals("400", property("service.cmRanking"));
        }

        @Test
        @DisplayName("the ranking is a String property, which CM parses into an Integer")
        void theRankingIsDeclaredAsInteger() throws Exception {
            NodeList properties = descriptor.getElementsByTagName("property");
            for (int i = 0; i < properties.getLength(); i++) {
                Element property = (Element) properties.item(i);
                if ("service.cmRanking".equals(property.getAttribute("name"))) {
                    assertEquals("Integer", property.getAttribute("type"));
                    return;
                }
            }
            throw new AssertionError("no service.cmRanking property published");
        }

        @Test
        @DisplayName("the static resources are mounted under /crypto-plugin/*")
        void mountsTheStaticResources() {
            assertEquals("/crypto-plugin/*", property("osgi.http.whiteboard.resource.pattern"));
            assertEquals("static", property("osgi.http.whiteboard.resource.prefix"));
        }

        @Test
        @DisplayName("it provides both the Servlet and the ConfigurationPlugin service")
        void providesBothServices() {
            NodeList provides = descriptor.getElementsByTagName("provide");
            assertEquals(2, provides.getLength());
            assertEquals("jakarta.servlet.Servlet", attribute(provides.item(0), "interface"));
            assertEquals("org.osgi.service.cm.ConfigurationPlugin", attribute(provides.item(1), "interface"));
        }

        @Test
        @DisplayName("the CryptoService is wired as the first constructor parameter")
        void wiresTheCryptoServiceAsAConstructorReference() {
            Node reference = descriptor.getElementsByTagName("reference").item(0);

            assertEquals("com.adeptj.modules.commons.crypto.CryptoService", attribute(reference, "interface"));
            assertEquals("0", attribute(reference, "parameter"));
        }

        @Test
        @DisplayName("the component is implemented by this class")
        void namesTheImplementationClass() {
            assertEquals("com.adeptj.modules.webconsole.plugins.crypto.CryptoPlugin",
                    attribute(descriptor.getElementsByTagName("implementation").item(0), "class"));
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
