/*
###############################################################################
#                                                                             #
#    Copyright 2016-2024, AdeptJ (http://www.adeptj.com)                      #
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

package com.adeptj.modules.restclient.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link AntPathMatcher}.
 *
 * <p>Every expectation below was recorded against the implementation itself, so the suite also pins
 * down the quirks inherited from the upstream library this matcher was borrowed from: {@code /**}
 * matches an empty path, {@code /api/**} matches {@code /api} without a trailing slash, URI template
 * variables are not supported at all and {@code ignoreCase} compares raw ASCII values.</p>
 */
@DisplayName("AntPathMatcher")
class AntPathMatcherTest {

    private static final AntPathMatcher MATCHER = AntPathMatcher.builder().build();

    private static final AntPathMatcher IGNORE_CASE = AntPathMatcher.builder().withIgnoreCase().build();

    private static final AntPathMatcher MATCH_START = AntPathMatcher.builder().withMatchStart().build();

    private static final AntPathMatcher TRIM_TOKENS = AntPathMatcher.builder().withTrimTokens().build();

    private static final AntPathMatcher DOT_SEPARATOR = AntPathMatcher.builder().withPathSeparator('.').build();

    @Nested
    @DisplayName("#isMatch - literal patterns")
    class LiteralPatterns {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                '/api/users'      | '/api/users'   | true
                '/api/users/1'    | '/api/users/1' | true
                '/api'            | '/api'         | true
                '/'               | '/'            | true
                'api'             | 'api'          | true
                '/api/users'      | '/api/user'    | false
                '/api/users'      | '/api/users/2' | false
                '/api'            | '/api/'        | false
                '/api'            | 'api'          | false
                'users'           | 'api/users'    | false
                '/API/users'      | '/api/users'   | false
                '/api/users'      | '/API/users'   | false
                """)
        void comparesEveryCharacterLiterally(String pattern, String path, boolean expected) {
            assertEquals(expected, MATCHER.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @Test
        @DisplayName("is case sensitive by default")
        void isCaseSensitiveByDefault() {
            assertFalse(MATCHER.isMatch("/API", "/api"));
            assertFalse(MATCHER.isMatch("/api", "/API"));
        }

        @Test
        @DisplayName("a pattern that is longer than the path never matches")
        void longerPatternDoesNotMatch() {
            assertFalse(MATCHER.isMatch("/api/users", "/api"));
        }

        @Test
        @DisplayName("a path that is longer than the pattern never matches")
        void longerPathDoesNotMatch() {
            assertFalse(MATCHER.isMatch("/api/users", "/api/users/1"));
        }
    }

    @Nested
    @DisplayName("#isMatch - empty pattern and path")
    class EmptyPatternAndPath {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                ''       | ''         | true
                ''       | '/'        | false
                ''       | '/api'     | false
                '/api'   | ''         | false
                '/'      | ''         | true
                '/*'     | ''         | false
                '/**'    | ''         | true
                '**'     | ''         | true
                '*'      | ''         | true
                '?'      | ''         | false
                '/api/*' | ''         | false
                """)
        @DisplayName("an empty pattern matches only an empty path, wildcards are far more lenient")
        void handlesEmptyValues(String pattern, String path, boolean expected) {
            assertEquals(expected, MATCHER.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/api", "**", "*", "?", " "})
        @DisplayName("a null argument fails with NullPointerException, no defensive check")
        void nullArgumentsThrow(String pattern) {
            assertThrows(NullPointerException.class, () -> MATCHER.isMatch(null, pattern));
            assertThrows(NullPointerException.class, () -> MATCHER.isMatch(pattern, null));
        }
    }

    @Nested
    @DisplayName("#isMatch - single character wildcard")
    class QuestionMarkWildcard {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                '/api/?'  | '/api/u'    | true
                '/a?c'    | '/abc'      | true
                '/a?c'    | '/aXc'      | true
                '?'       | 'a'         | true
                '??'      | 'ab'        | true
                '/api/?'  | '/api/us'   | false
                '/api/?'  | '/api/'     | false
                '/a?c'    | '/ac'       | false
                '/a?c'    | '/abbc'     | false
                'a?'      | 'ab'        | true
                """)
        void matchesExactlyOneCharacter(String pattern, String path, boolean expected) {
            assertEquals(expected, MATCHER.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @Test
        @DisplayName("? matches the path separator too, it is not a segment wildcard")
        void questionMarkMatchesTheSeparator() {
            assertTrue(MATCHER.isMatch("?", "/"));
            assertTrue(MATCHER.isMatch("/a?b", "/a/b"));
        }
    }

    @Nested
    @DisplayName("#isMatch - single asterisk wildcard")
    class SingleAsteriskWildcard {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                '/api/*'     | '/api/'          | true
                '/api/*'     | '/api/users'     | true
                '/api/*'     | '/api/users/1'   | false
                '/api/*'     | '/api//'         | false
                '*'          | 'abc'            | true
                '*'          | 'a*b'            | true
                '/api/*sers' | '/api/users'     | true
                '/api/*'     | '/api/users/'    | false
                '*'          | '/abc'           | false
                '/api/*/*'   | '/api/users/1'   | true
                '/api/*/x'   | '/api/users/1'   | false
                """)
        void matchesAnyCharactersWithinOneSegment(String pattern, String path, boolean expected) {
            assertEquals(expected, MATCHER.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "", "a", "a-b", "a.b", "a b", "***"})
        @DisplayName("a bare * matches a separator-free path, including the empty one")
        void bareAsteriskMatchesSegment(String path) {
            assertTrue(MATCHER.isMatch("*", path), () -> "bare * vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/abc", "/a/b", "a/b", "/api/users/1"})
        @DisplayName("a bare * never crosses a path separator")
        void bareAsteriskDoesNotCrossSeparator(String path) {
            assertFalse(MATCHER.isMatch("*", path), () -> "bare * vs " + path);
        }
    }

    @Nested
    @DisplayName("#isMatch - double asterisk wildcard")
    class DoubleAsteriskWildcard {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                '/**'              | '/'              | true
                '/**'              | '/api'           | true
                '/**'              | '/api/users'     | true
                '/api/**'          | '/api/'          | true
                '/api/**'          | '/api/users'     | true
                '/api/**'          | '/api/users/1'   | true
                '/api/**'          | '/api/a/b/c/d'   | true
                '/**/users'        | '/users'         | true
                '/**/users'        | '/api/users'     | true
                '/**/users'        | '/api/v1/users'  | true
                '/**/users'        | '/api/v1'        | false
                '/api/**/1'        | '/api/users/1'   | true
                '/api/**/1'        | '/api/1'         | true
                '/api/**'          | '/apixyz'        | false
                '/api/users/**'    | '/api/users'     | true
                '/**/users/**'     | '/api/users/1'   | true
                """)
        void matchesZeroOrMoreDirectories(String pattern, String path, boolean expected) {
            assertEquals(expected, MATCHER.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/api", "/api/", "/api/users", "/api/users/1", "/api/anything/at/all"})
        @DisplayName("the documented /api/** plugin pattern covers the whole subtree")
        void coversTheWholeSubtree(String path) {
            assertTrue(MATCHER.isMatch("/api/**", path), () -> "/api/** vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/anything/at/all", "/apixyz", "", "api/users"})
        @DisplayName("paths outside the /api/ subtree are never covered")
        void doesNotCoverOutsideTheSubtree(String path) {
            assertFalse(MATCHER.isMatch("/api/**", path), () -> "/api/** vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"a/b", "", "abc", "a/b/c", "/x"})
        @DisplayName("a bare ** matches anything, separators included")
        void bareDoubleAsteriskMatchesEverything(String path) {
            assertTrue(MATCHER.isMatch("**", path), () -> "bare ** vs " + path);
        }

        @Test
        @DisplayName("/** also matches the empty path, unlike /* - asymmetric leniency")
        void doubleAsteriskMatchesEmptyPath() {
            assertTrue(MATCHER.isMatch("/**", ""), "/** vs ''");
            assertFalse(MATCHER.isMatch("/*", ""), "/* vs ''");
        }

        @Test
        @DisplayName("/api/** matches /api even without a trailing separator")
        void doubleAsteriskMatchesTheParentSegment() {
            assertTrue(MATCHER.isMatch("/api/**", "/api"), "/api/** vs /api");
            assertTrue(MATCHER.isMatch("/api/**", "/api/"), "/api/** vs /api/");
        }

        @Test
        @DisplayName("** requires the preceding separator to be present in the path")
        void doubleAsteriskRequiresTheSeparator() {
            assertFalse(MATCHER.isMatch("/api/**", "/apixyz"));
        }
    }

    @Nested
    @DisplayName("#isMatch - URI template variables are not supported")
    class UriTemplateVariables {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                '/api/{id}' | '/api/{id}' | true
                '/api/{id}' | '/api/1'    | false
                '/api/{id}' | '/api/abc'  | false
                '/{a}/{b}'  | '/x/y'      | false
                """)
        @DisplayName("braces are ordinary characters, there is no capture group support")
        void bracesAreOrdinaryCharacters(String pattern, String path, boolean expected) {
            assertEquals(expected, MATCHER.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @Test
        @DisplayName("the public surface is isMatch and builder only - no match capture API")
        void publicApiExposesNoCapture() {
            Set<String> publicMethods = Arrays.stream(AntPathMatcher.class.getDeclaredMethods())
                    .filter(method -> Modifier.isPublic(method.getModifiers()))
                    .map(Method::getName)
                    .collect(Collectors.toSet());
            assertEquals(Set.of("isMatch", "builder"), publicMethods);
        }
    }

    @Nested
    @DisplayName("#builder - withIgnoreCase")
    class IgnoreCase {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                '/API/USERS'   | '/api/users'   | true
                '/api/users'   | '/API/USERS'   | true
                '/Api/Users'   | '/aPi/uSers'   | true
                '/A?C'         | '/abc'         | true
                '/a?c'         | '/AXC'         | true
                '/api/users'   | '/api/user'    | false
                '/api/users'   | '/api/userss'  | false
                '/1'           | '/1'           | true
                '/api'         | '/api '        | false
                """)
        void comparesIgnoringAsciiCase(String pattern, String path, boolean expected) {
            assertEquals(expected, IGNORE_CASE.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/API", "/Api", "/aPi", "/aPI", "/USERS", "/api/USERS"})
        @DisplayName("the default matcher stays case sensitive for the same inputs")
        void defaultMatcherIsCaseSensitive(String path) {
            assertFalse(MATCHER.isMatch("/api/users", path), () -> "/api/users vs " + path);
        }

        @Test
        @DisplayName("case folding is a raw ASCII +/- 32 test, so punctuation aliases match")
        void ignoresCaseIsAnAsciiOffsetHeuristic() {
            // 'O' (79) and '/' (47) differ by exactly 32, therefore they are 'equal' to this matcher
            assertTrue(IGNORE_CASE.isMatch("O", "/"), "'O' vs '/'");
            assertTrue(IGNORE_CASE.isMatch("/", "O"), "'/' vs 'O'");
            assertFalse(MATCHER.isMatch("O", "/"), "case sensitive 'O' vs '/'");
        }

        @Test
        @DisplayName("digits and other punctuation are matched exactly")
        void nonLettersStillMatchExactly() {
            assertTrue(IGNORE_CASE.isMatch("/api/users/1", "/api/users/1"));
            assertFalse(IGNORE_CASE.isMatch("/api/users/1", "/api/users/2"));
        }
    }

    @Nested
    @DisplayName("#builder - withMatchStart")
    class MatchStart {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                '/api'            | ''           | true
                '/**'             | ''           | true
                '/api/users'      | '/api'       | true
                '/api/users/1'    | '/api/users' | true
                '/api/users'      | '/api/'      | false
                '/api'            | '/api'       | true
                '/api'            | '/api/users' | false
                '/api/users'      | '/api/user'  | false
                '/api'            | 'api'        | false
                """)
        void matchesAsFarAsTheBasePathGoes(String pattern, String path, boolean expected) {
            assertEquals(expected, MATCH_START.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "/api", "/api/"})
        @DisplayName("without matchStart the same prefixes do not match")
        void defaultMatcherRequiresAFullMatch(String path) {
            assertFalse(MATCHER.isMatch("/api/users", path), () -> "/api/users vs " + path);
        }

        @Test
        @DisplayName("matchStart does not turn a shorter pattern into a prefix match")
        void doesNotMatchForward() {
            assertFalse(MATCH_START.isMatch("/api", "/api/users"));
        }
    }

    @Nested
    @DisplayName("#builder - withTrimTokens")
    class TrimTokens {

        @ParameterizedTest(name = "{0} vs [{1}] -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                '/api'  | '  /api'  | true
                '/api'  | ' /api'   | true
                '/api'  | '/api'    | true
                '/api'  | ' /api '  | false
                '/api'  | '  /apis' | false
                ''      | '   '     | false
                ''      | ''        | true
                """)
        void skipsLeadingBlanksOfThePath(String pattern, String path, boolean expected) {
            assertEquals(expected, TRIM_TOKENS.isMatch(pattern, path), () -> pattern + " vs [" + path + "]");
        }

        @ParameterizedTest
        @ValueSource(strings = {"  /api", " /api"})
        @DisplayName("without trimTokens leading blanks make the match fail")
        void defaultMatcherDoesNotTrim(String path) {
            assertFalse(MATCHER.isMatch("/api", path), () -> "/api vs [" + path + "]");
        }

        @Test
        @DisplayName("trailing blanks are not trimmed")
        void trailingBlanksAreNotTrimmed() {
            assertFalse(TRIM_TOKENS.isMatch("/api", "/api "));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a path of only blanks throws StringIndexOutOfBoundsException")
        void allBlankPathThrows() {
            // skipBlanks() may return path.length() and the caller then does path.charAt(pointer)
            StringIndexOutOfBoundsException thrown = assertThrows(StringIndexOutOfBoundsException.class,
                    () -> TRIM_TOKENS.isMatch("/api", "   "));
            assertTrue(thrown.getMessage().contains("Index 3"), thrown.getMessage());
        }

        @Test
        @DisplayName("the same all-blank path is merely a mismatch without trimTokens")
        void allBlankPathWithoutTrimming() {
            assertFalse(MATCHER.isMatch("/api", "   "));
        }
    }

    @Nested
    @DisplayName("#builder - withPathSeparator")
    class CustomPathSeparator {

        @ParameterizedTest(name = "{0} vs {1} -> {2}")
        @CsvSource(delimiter = '|', textBlock = """
                'api.**.users' | 'api.a.users'   | true
                'api.**.users' | 'api.a.b.users' | true
                'api.**.users' | 'api.users'     | true
                'a.*'          | 'a.b'           | true
                'a.*'          | 'a.b.c'         | false
                'a.b.c'        | 'a.b.c'         | true
                'api/*'        | 'api/users'     | true
                'api/*'        | 'api/users/x'   | true
                'a.?'          | 'a.b'           | true
                """)
        void treatsTheConfiguredCharacterAsTheSegmentBoundary(String pattern, String path, boolean expected) {
            assertEquals(expected, DOT_SEPARATOR.isMatch(pattern, path), () -> pattern + " vs " + path);
        }

        @ParameterizedTest
        @ValueSource(strings = {"users", "x", "users/x"})
        @DisplayName("a slash is an ordinary character once '.' is the separator")
        void slashIsNotSpecialAnymore(String path) {
            assertTrue(DOT_SEPARATOR.isMatch("api/*", "api/" + path), () -> "api/* vs api/" + path);
        }

        @Test
        @DisplayName("the default separator is still '/' when a custom one is configured")
        void defaultSeparatorIsNoLongerSpecial() {
            assertTrue(DOT_SEPARATOR.isMatch("/a/*", "/a/b/c"), "/a/* vs /a/b/c with '.' separator");
        }
    }

    @Nested
    @DisplayName("#builder")
    class BuilderApi {

        @Test
        @DisplayName("builder() hands out a fresh builder every time")
        void returnsANewBuilder() {
            assertNotSame(AntPathMatcher.builder(), AntPathMatcher.builder());
        }

        @Test
        @DisplayName("every with* method is fluent")
        void withMethodsReturnTheSameInstance() {
            AntPathMatcher.Builder builder = AntPathMatcher.builder();
            assertSame(builder, builder.withPathSeparator('.'));
            assertSame(builder, builder.withIgnoreCase());
            assertSame(builder, builder.withMatchStart());
            assertSame(builder, builder.withTrimTokens());
        }

        @Test
        @DisplayName("build can be called repeatedly and honours every configured option")
        void buildIsRepeatable() {
            AntPathMatcher.Builder builder = AntPathMatcher.builder()
                    .withPathSeparator('.')
                    .withIgnoreCase()
                    .withMatchStart()
                    .withTrimTokens();
            AntPathMatcher first = builder.build();
            AntPathMatcher second = builder.build();
            // every option is applied: '.' separator, ignore case, match start and trimmed blanks
            assertTrue(first.isMatch("A.**", "  a"), "A.** vs [  a]");
            // matchStart only helps once the pattern itself begins with the separator
            assertTrue(first.isMatch(".**", ""), ".** vs ''");
            assertFalse(first.isMatch("A.**", ""), "A.** vs ''");
            assertEquals(first.isMatch("a.**.b", "a.x.b"), second.isMatch("a.**.b", "a.x.b"));
            assertEquals(first.isMatch("/api", "/API"), second.isMatch("/api", "/API"));
        }

        @Test
        @DisplayName("options are independent: a default builder is case sensitive and full matching")
        void defaultsAreOff() {
            AntPathMatcher matcher = AntPathMatcher.builder().build();
            assertFalse(matcher.isMatch("/API", "/api"));
            assertFalse(matcher.isMatch("/api", ""));
            assertFalse(matcher.isMatch("/api", "  /api"));
            assertTrue(matcher.isMatch("/api/*", "/api/users"));
        }

        @Test
        @DisplayName("a matcher is reusable across many invocations")
        void matcherIsReusable() {
            for (int i = 0; i < 100; i++) {
                String path = "/api/users/" + i;
                assertTrue(MATCHER.isMatch("/api/**", path), () -> "/api/** vs " + path);
            }
        }
    }
}
