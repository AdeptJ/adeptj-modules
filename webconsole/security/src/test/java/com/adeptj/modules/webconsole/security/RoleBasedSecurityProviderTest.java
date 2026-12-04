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

package com.adeptj.modules.webconsole.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.felix.webconsole.spi.SecurityProvider;
import org.h2.mvstore.MVMap;
import org.h2.mvstore.MVStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
import static org.mockito.Mockito.when;

/**
 * Tests for {@link RoleBasedSecurityProvider}, the Felix Web Console security provider that authorizes by role.
 *
 * <p>The servlet objects and the metatype configuration are mocks, so no container, no realm and no network is
 * involved. The H2 MVStore the provider writes the admin credential to is a plain local file, so those tests run
 * against a fresh temporary directory per test.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("RoleBasedSecurityProvider")
class RoleBasedSecurityProviderTest {

    private static final String COMPONENT_DESCRIPTOR =
            "/OSGI-INF/com.adeptj.modules.webconsole.security.RoleBasedSecurityProvider.xml";

    private static final String METATYPE_DESCRIPTOR =
            "/OSGI-INF/metatype/com.adeptj.modules.webconsole.security.RoleBasedSecurityProvider"
                    + "$WebConsoleSecurityConfig.xml";

    @TempDir
    private Path tempDirectory;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    private RoleBasedSecurityProvider provider;

    @BeforeEach
    void activateTheProvider() {
        provider = new RoleBasedSecurityProvider();
        provider.start(config(new String[] {"OSGiAdmin"}, "/admin/logout"));
    }

    private static RoleBasedSecurityProvider.WebConsoleSecurityConfig config(String[] roles, String logoutUri) {
        RoleBasedSecurityProvider.WebConsoleSecurityConfig config = aConfig();
        when(config.roles()).thenReturn(roles);
        when(config.logout_uri()).thenReturn(logoutUri);
        return config;
    }

    private static RoleBasedSecurityProvider.WebConsoleSecurityConfig aConfig() {
        return mock(RoleBasedSecurityProvider.WebConsoleSecurityConfig.class);
    }

    private String storePath(String name) {
        return tempDirectory.resolve(name).toString();
    }

    /**
     * A configuration that would store the given password in the temporary directory.
     */
    private RoleBasedSecurityProvider.WebConsoleSecurityConfig aConfigWithStore(String password) {
        RoleBasedSecurityProvider.WebConsoleSecurityConfig config = config(new String[] {"OSGiAdmin"}, "/admin/logout");
        when(config.admin_password()).thenReturn(password);
        when(config.credentials_store_name()).thenReturn(storePath("credentials.dat"));
        when(config.credentials_map_name()).thenReturn("adminCredentials");
        return config;
    }

    private String readStoredCredential(String storeFile, String mapName) {
        try (MVStore store = MVStore.open(storePath(storeFile))) {
            MVMap<String, String> credentials = store.openMap(mapName);
            return credentials.get("admin");
        }
    }

    /**
     * The provider stores {@code base64(sha256(password))}, recomputed here independently.
     */
    private static String sha256Of(String password) {
        return Base64.getEncoder().encodeToString(sha256Bytes(password));
    }

    private static byte[] sha256Bytes(String password) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(password.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private static byte[] fromHex(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }

    private static Document parse(String resource) throws Exception {
        try (InputStream in = RoleBasedSecurityProviderTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, "missing OSGI-INF descriptor on the test classpath: " + resource);
            return DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new ByteArrayInputStream(in.readAllBytes()));
        }
    }

    private static String attribute(Node node, String name) {
        return node.getAttributes().getNamedItem(name).getNodeValue();
    }

    @Nested
    @DisplayName("#authorize(Object, String)")
    class Authorize {

        @Test
        @DisplayName("a configured role is authorized")
        void aConfiguredRoleIsAuthorized() {
            assertTrue(provider.authorize(new Object(), "OSGiAdmin"));
        }

        @Test
        @DisplayName("an unconfigured role is not authorized")
        void anUnconfiguredRoleIsNotAuthorized() {
            assertFalse(provider.authorize(new Object(), "Monitor"));
        }

        @ParameterizedTest(name = "the role [{0}] is not authorized")
        @ValueSource(strings = {"osgiadmin", "OSGIADMIN", " osgiadmin", "OSGiAdmin ", "OSGi", ""})
        void matchingIsExact(String role) {
            assertFalse(provider.authorize(new Object(), role));
        }

        @Test
        @DisplayName("a null role is not authorized")
        void aNullRoleIsNotAuthorized() {
            assertFalse(provider.authorize(new Object(), null));
        }

        @ParameterizedTest(name = "the user argument {0} makes no difference")
        @CsvSource({"null", "empty", "other"})
        void theUserIsNeverInspected(String kind) {
            Object user = switch (kind) {
                case "null" -> null;
                case "empty" -> "";
                default -> new Object();
            };

            assertTrue(provider.authorize(user, "OSGiAdmin"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: any configured role authorizes any authenticated caller")
        void everyConfiguredRoleAuthorizesEveryCaller() {
            provider.start(config(new String[] {"OSGiAdmin", "Monitor"}, "/admin/logout"));
            when(request.isUserInRole("Monitor")).thenReturn(true);
            Object caller = provider.authenticate(request, response);

            assertNotNull(caller, "the caller is only in Monitor");
            assertTrue(provider.authorize(caller, "OSGiAdmin"),
                    "authorize only compares the role against the configured list, never against the caller");
        }

        @Test
        @DisplayName("every configured role authorizes, whichever one the caller actually holds")
        void everyConfiguredRoleAuthorizes() {
            provider.start(config(new String[] {"A", "B", "C"}, "/admin/logout"));

            assertEquals(List.of(true, true, true),
                    List.of(provider.authorize(new Object(), "A"), provider.authorize(new Object(), "B"),
                            provider.authorize(new Object(), "C")));
            assertFalse(provider.authorize(new Object(), "D"));
        }

        @Test
        @DisplayName("no role at all authorizes nothing")
        void noRolesAuthorizeNothing() {
            provider.start(config(new String[0], "/admin/logout"));

            assertFalse(provider.authorize(new Object(), "OSGiAdmin"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: null roles are not guarded, so authorize dies with a NullPointerException")
        void nullRolesAreNotGuarded() {
            RoleBasedSecurityProvider.WebConsoleSecurityConfig config =
                    mock(RoleBasedSecurityProvider.WebConsoleSecurityConfig.class);
            when(config.logout_uri()).thenReturn("/admin/logout");

            provider.start(config);

            assertThrows(NullPointerException.class, () -> provider.authorize(new Object(), "OSGiAdmin"));
        }

        @Test
        @DisplayName("duplicate roles are harmless")
        void duplicatesAreHarmless() {
            provider.start(config(new String[] {"Admin", "Admin"}, "/admin/logout"));

            assertTrue(provider.authorize(new Object(), "Admin"));
            assertFalse(provider.authorize(new Object(), "Other"));
        }

        @Test
        @DisplayName("a reconfiguration takes effect immediately")
        void reconfigurationTakesEffectImmediately() {
            provider.start(config(new String[] {"Monitor"}, "/admin/logout"));

            assertFalse(provider.authorize(new Object(), "OSGiAdmin"));
            assertTrue(provider.authorize(new Object(), "Monitor"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: the configured array is kept by reference, so mutating it changes authorization")
        void theConfiguredArrayIsAliased() {
            String[] roles = {"OSGiAdmin"};
            provider.start(config(roles, "/admin/logout"));

            roles[0] = "Changed";

            assertFalse(provider.authorize(new Object(), "OSGiAdmin"));
            assertTrue(provider.authorize(new Object(), "Changed"));
        }

        @Test
        @DisplayName("a whitespace role matches only itself")
        void aWhitespaceRoleMatchesOnlyItself() {
            provider.start(config(new String[] {" "}, "/admin/logout"));

            assertTrue(provider.authorize(new Object(), " "));
            assertFalse(provider.authorize(new Object(), ""));
        }

        @Test
        @DisplayName("a null entry in the roles array authorizes a null role")
        void aNullRoleEntryMatchesANullRole() {
            provider.start(config(new String[] {null}, "/admin/logout"));

            assertTrue(provider.authorize(new Object(), null));
        }
    }

    @Nested
    @DisplayName("#authenticate(HttpServletRequest, HttpServletResponse)")
    class Authenticate {

        @Test
        @DisplayName("a caller in a configured role is authenticated")
        void aCallerInRoleIsAuthenticated() {
            when(request.isUserInRole("OSGiAdmin")).thenReturn(true);

            assertInstanceOf(Principal.class, provider.authenticate(request, response));
        }

        @Test
        @DisplayName("the returned principal is named admin")
        void thePrincipalIsNamedAdmin() {
            when(request.isUserInRole("OSGiAdmin")).thenReturn(true);

            Principal principal = (Principal) provider.authenticate(request, response);

            assertNotNull(principal);
            assertEquals("admin", principal.getName());
        }

        @Test
        @DisplayName("SUSPECTED BUG: the principal claims to be admin whoever the caller really is")
        void thePrincipalAlwaysClaimsToBeAdmin() {
            when(request.isUserInRole("OSGiAdmin")).thenReturn(true);

            Principal first = (Principal) provider.authenticate(request, response);
            Principal second = (Principal) provider.authenticate(request, response);

            assertEquals("admin", first.getName());
            assertEquals("admin", second.getName());
            // The lambda captures nothing, so the very same instance serves every request.
            assertSame(first, second);
            verify(request, never()).getRemoteUser();
            verify(request, never()).getUserPrincipal();
        }

        @Test
        @DisplayName("a caller in no configured role is not authenticated")
        void aCallerInNoRoleIsNotAuthenticated() {
            assertNull(provider.authenticate(request, response));
        }

        @Test
        @DisplayName("the caller is asked about every configured role until one matches")
        void theRolesAreAskedInOrderAndStopAtTheFirstMatch() {
            provider.start(config(new String[] {"A", "B", "C"}, "/admin/logout"));
            when(request.isUserInRole("B")).thenReturn(true);

            assertNotNull(provider.authenticate(request, response));

            verify(request).isUserInRole("A");
            verify(request).isUserInRole("B");
            verify(request, never()).isUserInRole("C");
        }

        @Test
        @DisplayName("when nothing matches, every role has been asked exactly once")
        void everyRoleIsAskedWhenNoneMatches() {
            provider.start(config(new String[] {"A", "B", "C"}, "/admin/logout"));

            assertNull(provider.authenticate(request, response));

            verify(request, times(3)).isUserInRole(anyString());
        }

        @Test
        @DisplayName("the very same request and response objects are the ones consulted")
        void theVerySameRequestIsConsulted() {
            when(request.isUserInRole("OSGiAdmin")).thenReturn(true);

            provider.authenticate(request, response);

            verify(request).isUserInRole("OSGiAdmin");
        }

        @Test
        @DisplayName("the response is never written to, not even on failure")
        void theResponseIsNeverWrittenTo() {
            assertNull(provider.authenticate(request, response));

            verifyNoInteractions(response);
        }

        @Test
        @DisplayName("an empty role list authenticates nobody without asking anything")
        void noRolesAuthenticatesNobody() {
            provider.start(config(new String[0], "/admin/logout"));

            assertNull(provider.authenticate(request, response));

            verifyNoInteractions(request);
        }

        @Test
        @DisplayName("SUSPECTED BUG: null roles are not guarded, so authentication dies with a NullPointerException")
        void nullRolesAreNotGuarded() {
            RoleBasedSecurityProvider.WebConsoleSecurityConfig config =
                    mock(RoleBasedSecurityProvider.WebConsoleSecurityConfig.class);
            when(config.logout_uri()).thenReturn("/admin/logout");

            provider.start(config);

            assertThrows(NullPointerException.class, () -> provider.authenticate(request, response));
        }

        @Test
        @DisplayName("a container that refuses to answer propagates")
        void aFailingContainerPropagates() {
            IllegalStateException failure = new IllegalStateException("no security realm");
            when(request.isUserInRole("OSGiAdmin")).thenThrow(failure);

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> provider.authenticate(request, response)));
        }

        @Test
        @DisplayName("a caller in the last configured role is authenticated too")
        void theLastRoleAuthenticatesToo() {
            provider.start(config(new String[] {"A", "B", "C"}, "/admin/logout"));
            when(request.isUserInRole("C")).thenReturn(true);

            assertInstanceOf(Principal.class, provider.authenticate(request, response));
        }

        @Test
        @DisplayName("the role check is case sensitive, so a differently spelled role fails")
        void theRoleCheckIsCaseSensitive() {
            when(request.isUserInRole("osgiadmin")).thenReturn(true);

            assertNull(provider.authenticate(request, response));

            verify(request).isUserInRole("OSGiAdmin");
        }
    }

    @Nested
    @DisplayName("#logout(HttpServletRequest, HttpServletResponse)")
    class Logout {

        @Test
        @DisplayName("the response is turned into a 302 to the configured URI")
        void answersWithATemporaryRedirect() {
            provider.logout(request, response);

            verify(response).setStatus(HttpServletResponse.SC_FOUND);
            verify(response).setHeader("Location", "/admin/logout");
        }

        @Test
        @DisplayName("the redirect status is 302 and the header is Location")
        void usesTheLiteralContract() {
            assertEquals(302, HttpServletResponse.SC_FOUND);

            provider.logout(request, response);

            verify(response).setStatus(302);
            verify(response).setHeader(eq("Location"),
                    eq("/admin/logout"));
        }

        @Test
        @DisplayName("sendRedirect is never used, so no IllegalStateException can be thrown here")
        void sendRedirectIsNeverUsed() throws Exception {
            provider.logout(request, response);

            verify(response, never()).sendRedirect(anyString());
        }

        @Test
        @DisplayName("the session is left alone, the console invalidates it after this method")
        void theSessionIsLeftAlone() {
            provider.logout(request, response);

            verifyNoInteractions(request);
        }

        @Test
        @DisplayName("the redirect target follows a reconfiguration")
        void followsAReconfiguration() {
            provider.start(config(new String[] {"OSGiAdmin"}, "/system/console/logout"));

            provider.logout(request, response);

            verify(response).setHeader("Location", "/system/console/logout");
        }

        @Test
        @DisplayName("SUSPECTED BUG: a blank logout URI still produces a redirect, to nowhere")
        void aBlankUriStillRedirects() {
            provider.start(config(new String[] {"OSGiAdmin"}, ""));

            provider.logout(request, response);

            verify(response).setStatus(302);
            verify(response).setHeader("Location", "");
        }

        @Test
        @DisplayName("SUSPECTED BUG: an unconfigured logout URI produces a 302 with an empty Location header")
        void aNullUriStillRedirects() {
            provider.start(config(new String[] {"OSGiAdmin"}, null));

            provider.logout(request, response);

            verify(response).setStatus(302);
            verify(response).setHeader("Location", null);
        }

        @Test
        @DisplayName("each logout writes the pair again")
        void repeatedLogoutsWriteAgain() {
            provider.logout(request, response);
            provider.logout(request, response);

            verify(response, times(2)).setStatus(302);
            verify(response, times(2)).setHeader("Location", "/admin/logout");
        }

        @Test
        @DisplayName("logout is independent of the configured roles")
        void logoutIsIndependentOfTheRoles() {
            provider.start(config(new String[0], "/gone"));

            assertDoesNotThrow(() -> provider.logout(request, response));

            verify(response).setHeader("Location", "/gone");
        }
    }

    @Nested
    @DisplayName("class contract")
    class Contract {

        @Test
        @DisplayName("it is a public, non abstract Felix SecurityProvider")
        void isASecurityProvider() {
            assertTrue(Modifier.isPublic(RoleBasedSecurityProvider.class.getModifiers()));
            assertFalse(Modifier.isAbstract(RoleBasedSecurityProvider.class.getModifiers()));
            assertInstanceOf(SecurityProvider.class, provider);
        }

        @Test
        @DisplayName("the provider id property is the one the Web Console looks for")
        void theProviderIdPropertyIsTheConsoleS() {
            assertEquals("webconsole.security.provider.id",
                    SecurityProvider.PROPERTY_ID);
        }

        @Test
        @DisplayName("it is instantiable with a public no-arg constructor, as SCR needs")
        void isInstantiableByScr() throws Exception {
            var constructor = RoleBasedSecurityProvider.class.getDeclaredConstructor();

            assertTrue(Modifier.isPublic(constructor.getModifiers()));
            assertInstanceOf(RoleBasedSecurityProvider.class, constructor.newInstance());
        }

        @Test
        @DisplayName("start is the activate and modified callback, and is protected")
        void startIsTheLifecycleCallback() throws Exception {
            Method start = RoleBasedSecurityProvider.class
                    .getDeclaredMethod("start", RoleBasedSecurityProvider.WebConsoleSecurityConfig.class);

            assertTrue(Modifier.isProtected(start.getModifiers()));
            assertEquals(void.class, start.getReturnType());
            assertEquals(1, start.getParameterCount());
        }

        @Test
        @DisplayName("the three interface methods are all it overrides")
        void overridesTheWholeInterface() {
            java.util.List<String> declared = Arrays
                    .stream(RoleBasedSecurityProvider.class.getDeclaredMethods())
                    .map(Method::getName)
                    .filter(name -> !name.startsWith("lambda$") && !name.startsWith("access$"))
                    .sorted()
                    .toList();

            assertEquals(List.of("authenticate", "authorize", "logout", "start"), declared);
        }

        @Test
        @DisplayName("the only instance state is the roles array and the logout URI")
        void theInstanceStateIsRolesAndTheLogoutUri() {
            java.util.List<String> instanceFields = Arrays
                    .stream(RoleBasedSecurityProvider.class.getDeclaredFields())
                    .filter(field -> !Modifier.isStatic(field.getModifiers()))
                    .map(Field::getName)
                    .sorted()
                    .toList();

            assertEquals(List.of("logoutURI", "roles"), instanceFields);
        }

        @Test
        @DisplayName("the fields are not volatile, the local copy is the only protection")
        void theStateIsNotVolatile() {
            Arrays.stream(RoleBasedSecurityProvider.class.getDeclaredFields())
                    .filter(field -> !Modifier.isStatic(field.getModifiers()))
                    .forEach(field -> assertFalse(Modifier.isVolatile(field.getModifiers()), field.getName()));
        }
    }

    @Nested
    @DisplayName("#start(WebConsoleSecurityConfig)")
    class Activation {

        @Test
        @DisplayName("activation applies the configured roles and logout URI")
        void appliesRolesAndTheLogoutUri() {
            provider.start(config(new String[] {"Operator"}, "/bye"));

            assertTrue(provider.authorize(new Object(), "Operator"));
            assertFalse(provider.authorize(new Object(), "OSGiAdmin"));

            provider.logout(request, response);

            verify(response).setHeader("Location", "/bye");
        }

        @Test
        @DisplayName("a modification reuses the same callback and replaces both values")
        void modificationReplacesTheValues() {
            provider.start(config(new String[] {"One"}, "/one"));
            provider.start(config(new String[] {"Two"}, "/two"));

            assertFalse(provider.authorize(new Object(), "One"));
            assertTrue(provider.authorize(new Object(), "Two"));

            provider.logout(request, response);

            verify(response, never()).setHeader("Location", "/one");
            verify(response).setHeader("Location", "/two");
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null configuration is not rejected, it NPEs")
        void aNullConfigurationIsNotRejected() {
            assertThrows(NullPointerException.class, () -> provider.start(null));
        }

        @Test
        @DisplayName("a null admin password leaves the credentials store untouched")
        void aNullPasswordStoresNothing() {
            RoleBasedSecurityProvider.WebConsoleSecurityConfig config = aConfig();
            when(config.roles()).thenReturn(new String[] {"OSGiAdmin"});
            when(config.logout_uri()).thenReturn("/admin/logout");
            when(config.admin_password()).thenReturn(null);

            provider.start(config);

            assertFalse(Files.exists(tempDirectory.resolve("credentials.dat")));
        }

        @Test
        @DisplayName("an empty admin password leaves the credentials store untouched")
        void anEmptyPasswordStoresNothing() {
            RoleBasedSecurityProvider.WebConsoleSecurityConfig config = aConfigWithStore("");

            provider.start(config);

            assertFalse(Files.exists(tempDirectory.resolve("credentials.dat")));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a whitespace only password is accepted and stored")
        void aWhitespacePasswordIsStored() {
            provider.start(aConfigWithStore(" "));

            assertEquals(sha256Of(" "), readStoredCredential("credentials.dat", "adminCredentials"));
        }

        @Test
        @DisplayName("the admin password is stored base64 encoded over its SHA-256 digest")
        void storesTheBase64Sha256OfThePassword() {
            provider.start(aConfigWithStore("abc"));

            // Published SHA-256 vector for the input "abc".
            byte[] digest = fromHex("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");

            assertEquals(Base64.getEncoder().encodeToString(digest),
                    readStoredCredential("credentials.dat", "adminCredentials"));
        }

        @Test
        @DisplayName("the stored credential is 32 bytes of digest, never the password itself")
        void theStoredValueIsADigestNotThePassword() {
            provider.start(aConfigWithStore("abc"));

            String stored = readStoredCredential("credentials.dat", "adminCredentials");

            byte[] decoded = Base64.getDecoder().decode(stored);

            assertEquals(32, decoded.length);
            assertArrayEquals(sha256Bytes("abc"), decoded);
            assertFalse(stored.contains("abc"), stored);
        }

        @Test
        @DisplayName("the credential is stored under the admin key, alone in the map")
        void theCredentialIsStoredUnderTheAdminKey() {
            provider.start(aConfigWithStore("abc"));

            try (MVStore store = MVStore.open(storePath("credentials.dat"))) {
                MVMap<String, String> credentials = store.openMap("adminCredentials");

                assertEquals(Set.of("admin"), credentials.keySet());
            }
        }

        @Test
        @DisplayName("the configured store and map names are honoured")
        void theConfiguredNamesAreHonoured() {
            RoleBasedSecurityProvider.WebConsoleSecurityConfig config = aConfig();
            when(config.roles()).thenReturn(new String[] {"OSGiAdmin"});
            when(config.logout_uri()).thenReturn("/admin/logout");
            when(config.admin_password()).thenReturn("abc");
            when(config.credentials_store_name()).thenReturn(storePath("custom.dat"));
            when(config.credentials_map_name()).thenReturn("customMap");

            provider.start(config);

            assertEquals(sha256Of("abc"), readStoredCredential("custom.dat", "customMap"));
            assertFalse(Files.exists(tempDirectory.resolve("credentials.dat")));
        }

        @Test
        @DisplayName("the store is closed by the activation, so its file can be reopened at once")
        void theStoreIsClosedAgain() {
            provider.start(aConfigWithStore("abc"));

            assertDoesNotThrow(() -> {
                try (MVStore store = MVStore.open(storePath("credentials.dat"))) {
                    assertNotNull(store.openMap("adminCredentials").get("admin"));
                }
            }, "a leaked MVStore lock would fail here");
        }

        @Test
        @DisplayName("a second activation overwrites the stored credential instead of adding one")
        void aSecondActivationOverwritesTheCredential() {
            provider.start(aConfigWithStore("abc"));
            provider.start(aConfigWithStore("abcd"));

            assertNotEquals(sha256Of("abc"), readStoredCredential("credentials.dat", "adminCredentials"));
            assertEquals(sha256Of("abcd"), readStoredCredential("credentials.dat", "adminCredentials"));
            try (MVStore store = MVStore.open(storePath("credentials.dat"))) {
                assertEquals(1, store.openMap("adminCredentials").size());
            }
        }

        @Test
        @DisplayName("a password is hashed from its UTF-8 bytes")
        void aUnicodePasswordIsHashedFromItsUtf8Bytes() {
            String password = "pässwörd";

            provider.start(aConfigWithStore(password));

            assertEquals(sha256Of(password), readStoredCredential("credentials.dat", "adminCredentials"));
        }

        @Test
        @DisplayName("activation with a password still leaves the roles usable")
        void activationWithACredentialKeepsTheProviderUsable() {
            provider.start(aConfigWithStore("abc"));

            assertTrue(provider.authorize(new Object(), "OSGiAdmin"));
        }
    }

    @Nested
    @DisplayName("metatype definition")
    class Metatype {

        @Test
        @DisplayName("the configuration type is a public annotation with five accessors")
        void isAnAnnotationWithFiveAccessors() {
            Class<?> ocd = RoleBasedSecurityProvider.WebConsoleSecurityConfig.class;

            assertTrue(ocd.isAnnotation());
            assertTrue(Modifier.isPublic(ocd.getModifiers()));
            assertEquals(5, Arrays.stream(ocd.getDeclaredMethods()).filter(method ->
                    method.getParameterCount() == 0).count());
        }

        @Test
        @DisplayName("the roles default is the single OSGiAdmin role")
        void theRolesDefaultIsOsgiAdmin() throws Exception {
            Object defaultValue = RoleBasedSecurityProvider.WebConsoleSecurityConfig.class
                    .getDeclaredMethod("roles").getDefaultValue();

            assertArrayEquals(new String[] {"OSGiAdmin"}, (String[]) defaultValue);
        }

        @ParameterizedTest(name = "{0} defaults to {1}")
        @CsvSource({"logout_uri, /admin/logout", "credentials_store_name, credentials.dat",
                "credentials_map_name, adminCredentials"})
        void theStringDefaults(String accessor, String expected) throws Exception {
            assertEquals(expected, RoleBasedSecurityProvider.WebConsoleSecurityConfig.class
                    .getDeclaredMethod(accessor).getDefaultValue());
        }

        @Test
        @DisplayName("the admin password has no default, so it must be configured to be stored")
        void theAdminPasswordHasNoDefault() throws Exception {
            assertNull(RoleBasedSecurityProvider.WebConsoleSecurityConfig.class
                    .getDeclaredMethod("admin_password").getDefaultValue());
        }

        @Test
        @DisplayName("the declared constants are the defaults the descriptor publishes")
        void theDeclaredConstants() throws Exception {
            Class<?> ocd = RoleBasedSecurityProvider.WebConsoleSecurityConfig.class;

            assertEquals(100, ocd.getDeclaredField("ROLES_CARDINALITY").get(null));
            assertEquals("OSGiAdmin", ocd.getDeclaredField("ROLE_OSGI_ADMIN").get(null));
            assertEquals("/admin/logout", ocd.getDeclaredField("DEFAULT_LOGOUT_URI").get(null));
            assertEquals("credentials.dat", ocd.getDeclaredField("DEFAULT_CREDENTIALS_STORE").get(null));
            assertEquals("adminCredentials",
                    ocd.getDeclaredField("DEFAULT_ADMIN_CREDENTIALS_H2_MAP_NAME").get(null));
        }

        @Test
        @DisplayName("the accessor types are String arrays for roles and String elsewhere")
        void theAccessorTypes() throws Exception {
            Class<?> ocd = RoleBasedSecurityProvider.WebConsoleSecurityConfig.class;

            assertEquals(String[].class, ocd.getDeclaredMethod("roles").getReturnType());
            for (String accessor : List.of("logout_uri", "credentials_store_name",
                    "credentials_map_name", "admin_password")) {
                assertEquals(String.class, ocd.getDeclaredMethod(accessor).getReturnType(), accessor);
            }
        }
    }

    @Nested
    @DisplayName("OSGi descriptors")
    class Descriptors {

        private Document component;

        private Document metatype;

        @BeforeEach
        void readTheGeneratedDescriptors() throws Exception {
            component = parse(COMPONENT_DESCRIPTOR);
            metatype = parse(METATYPE_DESCRIPTOR);
        }

        @Test
        @DisplayName("the component is implemented by this provider")
        void namesTheImplementationClass() {
            assertEquals("com.adeptj.modules.webconsole.security.RoleBasedSecurityProvider",
                    attribute(component.getElementsByTagName("implementation").item(0), "class"));
        }

        @Test
        @DisplayName("the component is immediate and both callbacks are start")
        void isImmediateAndUsesStartForBothCallbacks() {
            Element componentElement = component.getDocumentElement();

            assertEquals("true", componentElement.getAttribute("immediate"));
            assertEquals("start", componentElement.getAttribute("activate"));
            assertEquals("start", componentElement.getAttribute("modified"));
        }

        @Test
        @DisplayName("it provides the Felix SecurityProvider service only")
        void providesTheSecurityProviderService() {
            NodeList provides = component.getElementsByTagName("provide");

            assertEquals(1, provides.getLength());
            assertEquals("org.apache.felix.webconsole.spi.SecurityProvider",
                    attribute(provides.item(0), "interface"));
        }

        @Test
        @DisplayName("it publishes the provider id the Web Console looks for")
        void publishesTheProviderId() {
            assertEquals("AdeptJ WebConsole SecurityProvider", componentProperty("webconsole.security.provider.id"));
        }

        @Test
        @DisplayName("the configuration defaults are published as component properties")
        void publishesTheConfigurationDefaults() {
            assertEquals("OSGiAdmin", componentProperty("roles"));
            assertEquals("/admin/logout", componentProperty("logout.uri"));
            assertEquals("credentials.dat", componentProperty("credentials.store.name"));
            assertEquals("adminCredentials", componentProperty("credentials.map.name"));
        }

        @Test
        @DisplayName("nothing is injected, the provider takes only its configuration")
        void declaresNoReferences() {
            assertEquals(0, component.getElementsByTagName("reference").getLength());
        }

        @Test
        @DisplayName("the OCD is named and described as the security configuration")
        void describesTheOcd() {
            Element ocd = (Element) metatype.getElementsByTagName("AD").item(0);

            assertEquals("roles", ocd.getAttribute("id"));
            assertEquals("AdeptJ OSGi WebConsole Security Configuration",
                    ((Element) metatype.getElementsByTagName("OCD").item(0)).getAttribute("name"));
            assertEquals("Roles, Admin password will be configured by this service.",
                    ((Element) metatype.getElementsByTagName("OCD").item(0)).getAttribute("description"));
        }

        @Test
        @DisplayName("roles accept up to a hundred entries")
        void rolesHaveTheDeclaredCardinality() {
            assertEquals("100", ((Element) metatype.getElementsByTagName("AD").item(0)).getAttribute("cardinality"));
        }

        @Test
        @DisplayName("the admin password is a Password type attribute, so it is never shown in clear")
        void theAdminPasswordIsAPasswordAttribute() {
            assertEquals("Password", attributeOfAdminPassword("type"));
        }

        @Test
        @DisplayName("the admin password attribute carries no default")
        void theAdminPasswordHasNoDefault() {
            assertFalse(adminPasswordAttribute().hasAttribute("default"));
        }

        @Test
        @DisplayName("every other attribute defaults to the declared constant")
        void theOtherAttributesCarryTheirDefaults() {
            assertEquals("OSGiAdmin", ad("roles").getAttribute("default"));
            assertEquals("/admin/logout", ad("logout.uri").getAttribute("default"));
            assertEquals("credentials.dat", ad("credentials.store.name").getAttribute("default"));
            assertEquals("adminCredentials", ad("credentials.map.name").getAttribute("default"));
        }

        @Test
        @DisplayName("the designation points the component at that OCD")
        void designatesTheOcdToTheComponent() {
            Element designate = (Element) metatype.getElementsByTagName("Object").item(0);

            assertEquals(((Element) metatype.getElementsByTagName("OCD").item(0)).getAttribute("id"),
                    designate.getAttribute("ocdref"));
            assertEquals("com.adeptj.modules.webconsole.security.RoleBasedSecurityProvider",
                    ((Element) metatype.getElementsByTagName("Designate").item(0)).getAttribute("pid"));
        }

        private Element ad(String id) {
            NodeList attributes = metatype.getElementsByTagName("AD");
            for (int i = 0; i < attributes.getLength(); i++) {
                Element attribute = (Element) attributes.item(i);
                if (id.equals(attribute.getAttribute("id"))) {
                    return attribute;
                }
            }
            throw new AssertionError("no AD " + id + " published");
        }

        private Element adminPasswordAttribute() {
            return ad("admin.password");
        }

        private String attributeOfAdminPassword(String name) {
            return adminPasswordAttribute().getAttribute(name);
        }

        private String componentProperty(String name) {
            NodeList properties = component.getElementsByTagName("property");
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
}
