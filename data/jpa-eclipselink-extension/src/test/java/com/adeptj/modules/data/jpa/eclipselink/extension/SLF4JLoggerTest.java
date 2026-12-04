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

package com.adeptj.modules.data.jpa.eclipselink.extension;

import org.eclipse.persistence.logging.AbstractSessionLog;
import org.eclipse.persistence.logging.LogCategory;
import org.eclipse.persistence.logging.LogLevel;
import org.eclipse.persistence.logging.SessionLogEntry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link SLF4JLogger}, the EclipseLink {@code SessionLog} that bridges to SLF4J.
 *
 * <p>No EclipseLink session and no database are involved: log entries are mocked
 * {@link SessionLogEntry} instances. The SLF4J binding in this module is {@code slf4j-simple} pinned to
 * {@code info} by {@code src/test/resources/simplelogger.properties}, which is what makes the
 * trace/debug fast-return branches in {@code log(SessionLogEntry)} observable: the bridge must not even
 * read the entry once it knows SLF4J would drop the record.</p>
 */
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("SLF4JLogger")
class SLF4JLoggerTest {

    /** {@code LogLevel} ids, as reported by EclipseLink 5: ALL=0 .. OFF=8. */
    private static final int ALL = 0;
    private static final int FINEST = 1;
    private static final int FINER = 2;
    private static final int FINE = 3;
    private static final int CONFIG = 4;
    private static final int INFO = 5;
    private static final int WARNING = 6;
    private static final int SEVERE = 7;
    private static final int OFF = 8;

    private static final String UNKNOWN_CATEGORY_MSG = "Unknown logging category name.";

    private static SLF4JLogger logger() {
        return new SLF4JLogger();
    }

    private static SessionLogEntry entry(String nameSpace, int level) {
        SessionLogEntry entry = mock(SessionLogEntry.class);
        when(entry.getNameSpace()).thenReturn(nameSpace);
        when(entry.getLevel()).thenReturn(level);
        when(entry.getMessage()).thenReturn("message for " + nameSpace);
        return entry;
    }

    private static LogLevel[] logLevels(SLF4JLogger logger) throws Exception {
        Field field = SLF4JLogger.class.getDeclaredField("logLevels");
        field.setAccessible(true);
        return (LogLevel[]) field.get(logger);
    }

    @Nested
    @DisplayName("#SLF4JLogger()")
    class Construction {

        @Test
        @DisplayName("it is an EclipseLink AbstractSessionLog, which is what eclipselink.logging.logger needs")
        void isAnAbstractSessionLog() {
            assertInstanceOf(AbstractSessionLog.class, logger());
            assertInstanceOf(org.eclipse.persistence.logging.SessionLog.class, logger());
        }

        @Test
        @DisplayName("EclipseLink instantiates it reflectively, so a public zero-argument constructor is required")
        void hasAPublicNoArgConstructor() throws Exception {
            assertEquals(1, SLF4JLogger.class.getDeclaredConstructors().length);
            assertTrue(Modifier.isPublic(SLF4JLogger.class.getDeclaredConstructor().getModifiers()));
            assertEquals(0, SLF4JLogger.class.getDeclaredConstructor().getParameterCount());
        }

        @Test
        @DisplayName("one level slot is allocated per EclipseLink log category")
        void allocatesOneSlotPerCategory() throws Exception {
            assertEquals(LogCategory.length, logLevels(logger()).length);
            assertEquals(24, LogCategory.length);
        }

        @Test
        @DisplayName("SUSPECTED BUG: the comment claims the default level is 0/ALL, but every slot starts at INFO")
        void everySlotStartsAtInfoNotAll() throws Exception {
            // The constructor comment says "default level is 0, which means ALL" and that the array is
            // filled with LogLevel.ALL. AbstractSessionLog#level actually defaults to INFO, so the array
            // is filled with INFO. Asserting the real behaviour: FINE (3) is NOT logged out of the box.
            LogLevel[] levels = logLevels(logger());
            assertTrue(Arrays.stream(levels).allMatch(LogLevel.INFO::equals), Arrays.toString(levels));
            assertEquals(INFO, logger().getLevel());
            assertFalse(logger().shouldLog(FINE));
        }

        @Test
        @DisplayName("each instance owns its own level array, so two loggers never share state")
        void instancesAreIndependent() throws Exception {
            SLF4JLogger first = logger();
            SLF4JLogger second = logger();

            first.setLevel(WARNING, "sql");

            assertEquals(WARNING, first.getLevel("sql"));
            assertEquals(INFO, second.getLevel("sql"));
            assertNotSame(logLevels(first), logLevels(second));
        }
    }

    @Nested
    @DisplayName("#getLevel() / #getLevel(String)")
    class GetLevel {

        @Test
        @DisplayName("the no-arg getter reads the ALL category slot")
        void readsTheAllSlot() throws Exception {
            SLF4JLogger logger = logger();
            logger.setLevel(WARNING);
            assertEquals(LogLevel.WARNING, logLevels(logger)[LogCategory.ALL.getId()]);
            assertEquals(WARNING, logger.getLevel());
        }

        @Test
        @DisplayName("the ALL category name resolves to the same slot as the no-arg getter")
        void allCategoryMatchesTheNoArgGetter() {
            SLF4JLogger logger = logger();
            logger.setLevel(SEVERE);
            assertEquals(logger.getLevel(), logger.getLevel("all"));
        }

        @ParameterizedTest(name = "category ''{0}'' (slot {1}) keeps its own level")
        @CsvSource({
                "cache, 1",
                "connection, 2",
                "ddl, 3",
                "jpa, 7",
                "sql, 20",
                "weaver, 22"
        })
        @DisplayName("a per-category level is stored in the slot belonging to that category")
        void perCategoryLevelsAreIndependent(String category, int slot) throws Exception {
            SLF4JLogger logger = logger();

            logger.setLevel(WARNING, category);

            assertEquals(WARNING, logger.getLevel(category));
            assertEquals(LogLevel.WARNING, logLevels(logger)[slot],
                    "category " + category + " belongs in slot " + slot);
            assertEquals(INFO, logger.getLevel(), "the default category must stay untouched");
        }

        @ParameterizedTest(name = "''{0}'' is a valid category name")
        @CsvSource({"sql", "SQL", "Sql", "query", "all"})
        @DisplayName("category names are matched case insensitively by EclipseLink")
        void categoryNamesAreCaseInsensitive(String name) {
            assertDoesNotThrow(() -> logger().getLevel(name));
        }

        @ParameterizedTest(name = "''{0}'' is rejected")
        @ValueSource(strings = {"nosuchcategory", "eclipselink.logging.sql", " jdbc", "sq"})
        @DisplayName("an unknown category name is an IllegalArgumentException with the exact message")
        void unknownCategoryNameIsRejected(String name) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> logger().getLevel(name));
            assertEquals(UNKNOWN_CATEGORY_MSG, thrown.getMessage());
        }

        @Test
        @DisplayName("SUSPECTED BUG: null and empty category names silently resolve to the ALL category")
        void nullAndEmptyNamesSilentlyMeanAll() {
            // LogCategory.toValue(null) and toValue("") both return LogCategory.ALL, so these do not
            // hit the "Unknown logging category name." guard at all.
            SLF4JLogger logger = logger();
            logger.setLevel(SEVERE);

            assertEquals(SEVERE, logger.getLevel(""));
            assertEquals(SEVERE, logger.getLevel(null));
        }

        @ParameterizedTest(name = "category id {0} ({1}) is readable by name")
        @EnumSource(LogCategory.class)
        @DisplayName("every EclipseLink log category is addressable by its own name")
        void everyCategoryIsAddressable(LogCategory category) {
            SLF4JLogger logger = logger();
            logger.setLevel(CONFIG, category.getName());
            assertEquals(CONFIG, logger.getLevel(category.getName()), category.getNameSpace());
        }
    }

    @Nested
    @DisplayName("#setLevel(int)")
    class SetLevel {

        @ParameterizedTest(name = "level {0} is accepted")
        @CsvSource({"0, ALL", "1, FINEST", "2, FINER", "3, FINE", "4, CONFIG", "5, INFO", "6, WARNING",
                "7, SEVERE", "8, OFF"})
        void everyValidLevelIsAccepted(int level, String name) throws Exception {
            SLF4JLogger logger = logger();

            logger.setLevel(level);

            assertEquals(level, logger.getLevel());
            assertEquals(LogLevel.valueOf(name), logLevels(logger)[LogCategory.ALL.getId()]);
        }

        @ParameterizedTest(name = "level {0} is rejected")
        @ValueSource(ints = {-1, -5, 9, 10, 99, 2147483647, -2147483648})
        @DisplayName("an out of range level is rejected by EclipseLink's LogLevel with its own message")
        void outOfRangeLevelsAreRejected(int level) {
            SLF4JLogger logger = logger();

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> logger.setLevel(level));

            // EclipseLink's own message, note the missing space before the number
            assertEquals("Log level ID " + level + "is out of range <0, 9>.", thrown.getMessage());
        }

        @Test
        @DisplayName("a rejected setLevel leaves the level array untouched")
        void rejectedSetLevelLeavesStateAlone() throws Exception {
            SLF4JLogger logger = logger();
            LogLevel[] before = logLevels(logger).clone();

            assertThrows(IllegalArgumentException.class, () -> logger.setLevel(99));

            assertArrayEquals(before, logLevels(logger));
        }

        @Test
        @DisplayName("setting the level only touches the ALL slot")
        void onlyTheAllSlotChanges() throws Exception {
            SLF4JLogger logger = logger();
            logger.setLevel(CONFIG, "sql");

            logger.setLevel(WARNING);

            assertEquals(WARNING, logger.getLevel());
            assertEquals(CONFIG, logger.getLevel("sql"));
        }

        @Test
        @DisplayName("the new level immediately changes what would be logged")
        void levelChangeAffectsShouldLog() {
            SLF4JLogger logger = logger();
            assertFalse(logger.shouldLog(FINE));

            logger.setLevel(FINE);

            assertTrue(logger.shouldLog(FINE));
            assertFalse(logger.shouldLog(FINER), "FINER is below FINE");
        }
    }

    @Nested
    @DisplayName("#setLevel(int, String)")
    class SetLevelForCategory {

        @Test
        @DisplayName("a category level is stored in its own slot")
        void storesInOwnSlot() throws Exception {
            SLF4JLogger logger = logger();

            logger.setLevel(SEVERE, "weaver");

            assertEquals(LogLevel.SEVERE, logLevels(logger)[LogCategory.WEAVER.getId()]);
            assertEquals(SEVERE, logger.getLevel("weaver"));
        }

        @Test
        @DisplayName("it never changes the default category")
        void doesNotChangeTheDefaultCategory() {
            SLF4JLogger logger = logger();

            logger.setLevel(SEVERE, "sql");

            assertEquals(INFO, logger.getLevel());
        }

        @ParameterizedTest(name = "level {0} for category sql")
        @CsvSource({"0", "3", "5", "8"})
        void everyValidLevelIsStoredForACategory(int level) {
            SLF4JLogger logger = logger();

            logger.setLevel(level, "sql");

            assertEquals(level, logger.getLevel("sql"));
        }

        @Test
        @DisplayName("an unknown category name is rejected before any state changes")
        void unknownCategoryIsRejected() throws Exception {
            SLF4JLogger logger = logger();
            LogLevel[] before = logLevels(logger).clone();

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> logger.setLevel(SEVERE, "nosuchcategory"));

            assertEquals(UNKNOWN_CATEGORY_MSG, thrown.getMessage());
            assertArrayEquals(before, logLevels(logger));
        }

        @Test
        @DisplayName("an out of range level is rejected before any state changes")
        void outOfRangeLevelIsRejected() throws Exception {
            SLF4JLogger logger = logger();
            LogLevel[] before = logLevels(logger).clone();

            assertThrows(IllegalArgumentException.class, () -> logger.setLevel(99, "sql"));

            assertArrayEquals(before, logLevels(logger));
        }

        @Test
        @DisplayName("unlike setLevel(int), the per-category setter does not delegate to AbstractSessionLog")
        void doesNotDelegateToTheSuperclass() {
            SLF4JLogger logger = logger();

            logger.setLevel(SEVERE, "sql");

            // AbstractSessionLog#getLevelString() reflects the superclass level, which stays at INFO
            assertEquals("INFO", logger.getLevelString());
        }

        @Test
        @DisplayName("SUSPECTED BUG: setLevel(int) delegates to the superclass first, setLevel(int,String) never does")
        void theTwoSettersDisagreeAboutTheSuperclassLevel() {
            SLF4JLogger perCategory = logger();
            perCategory.setLevel(SEVERE, "sql");
            assertEquals("INFO", perCategory.getLevelString());

            SLF4JLogger defaultCategory = logger();
            defaultCategory.setLevel(SEVERE);
            assertEquals("SEVERE", defaultCategory.getLevelString());
        }
    }

    @Nested
    @DisplayName("#shouldLog(int) / #shouldLog(int, String)")
    class ShouldLog {

        @ParameterizedTest(name = "default category: message level {0} -> {1}")
        @CsvSource({"0, false", "1, false", "2, false", "3, false", "4, false", "5, true", "6, true",
                "7, true", "8, true"})
        @DisplayName("at the default INFO level, everything from INFO up is logged")
        void defaultInfoThreshold(int level, boolean expected) {
            assertEquals(expected, logger().shouldLog(level));
        }

        @ParameterizedTest(name = "FINE threshold: message level {0} -> {1}")
        @CsvSource({"0, false", "1, false", "2, false", "3, true", "4, true", "5, true", "6, true",
                "7, true", "8, true"})
        @DisplayName("a FINE threshold lets FINE and everything above through")
        void fineThreshold(int level, boolean expected) {
            SLF4JLogger logger = logger();
            logger.setLevel(FINE);
            assertEquals(expected, logger.shouldLog(level));
        }

        @ParameterizedTest(name = "OFF threshold: message level {0} -> {1}")
        @CsvSource({"0, false", "1, false", "5, false", "7, false", "8, true"})
        @DisplayName("OFF only lets an OFF message through, which log() then silently drops")
        void offThreshold(int level, boolean expected) {
            SLF4JLogger logger = logger();
            logger.setLevel(OFF);
            assertEquals(expected, logger.shouldLog(level));
        }

        @Test
        @DisplayName("the per-category overload consults the category, not the default")
        void perCategoryConsultsItsOwnThreshold() {
            SLF4JLogger logger = logger();
            logger.setLevel(FINE, "sql");

            assertTrue(logger.shouldLog(FINE, "sql"));
            assertFalse(logger.shouldLog(FINE, "query"));
        }

        @ParameterizedTest(name = "category ''{0}'' is rejected")
        @ValueSource(strings = {"nosuchcategory", "eclipselink.logging.sql"})
        void unknownCategoryIsRejected(String category) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> logger().shouldLog(INFO, category));
            assertEquals(UNKNOWN_CATEGORY_MSG, thrown.getMessage());
        }

        @ParameterizedTest(name = "message level {0} -> shouldLog {1}")
        @CsvSource({
                "99, true",
                "100, true",
                "255, false",
                "256, false",
                "-1, false",
                "1000, false"
        })
        @DisplayName("SUSPECTED BUG: an out of range message level is not validated, only byte truncated")
        void outOfRangeMessageLevelsAreOnlyByteTruncated(int level, boolean expected) {
            // shouldLog casts the int to byte before comparing, so 99 stays above the threshold while 255
            // wraps to -1 and 256 wraps to 0. Nothing warns about the nonsensical level.
            assertEquals(expected, logger().shouldLog(level),
                    "(byte) " + level + " == " + (byte) level);
        }
    }

    @Nested
    @DisplayName("#log(SessionLogEntry)")
    class Log {

        @Test
        @DisplayName("a null entry is ignored instead of throwing")
        void nullEntryIsIgnored() {
            assertDoesNotThrow(() -> logger().log(null));
        }

        @Test
        @DisplayName("an entry whose namespace is not an EclipseLink category is dropped silently")
        void unknownNamespaceIsDroppedSilently() {
            SessionLogEntry entry = entry("no-such-category", SEVERE);

            assertDoesNotThrow(() -> logger().log(entry));

            // the namespace is inspected, and the method returns before the level is even read
            verify(entry).getNameSpace();
            verify(entry, never()).getLevel();
            verify(entry, never()).hasException();
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null namespace silently means the ALL category, not 'unknown'")
        void nullNamespaceIsTreatedAsTheAllCategory() {
            // LogCategory.toValue(null) returns LogCategory.ALL, so the "let's just return silently"
            // guard is not reached and the entry is logged under eclipselink.logging.all.
            SessionLogEntry entry = entry(null, SEVERE);

            assertDoesNotThrow(() -> logger().log(entry));

            verify(entry).getLevel();
            verify(entry).hasException();
        }

        @Test
        @DisplayName("an empty namespace also resolves to ALL and is therefore logged")
        void emptyNamespaceIsTreatedAsTheAllCategory() {
            SessionLogEntry entry = entry("", SEVERE);

            logger().log(entry);

            verify(entry).hasException();
        }

        @ParameterizedTest(name = "message level {0} below the INFO threshold is not read beyond the level")
        @CsvSource({"0", "1", "2", "3", "4"})
        @DisplayName("the EclipseLink threshold short-circuits before anything else is read")
        void belowThresholdShortCircuits(int level) {
            SessionLogEntry entry = entry("sql", level);

            logger().log(entry);

            verify(entry).getLevel();
            verify(entry, never()).hasException();
            verify(entry, never()).getMessage();
        }

        @ParameterizedTest(name = "message level {0} at or above INFO reaches the SLF4J call")
        @CsvSource({"5", "6", "7"})
        @DisplayName("at, or above, the threshold the entry is rendered")
        void atOrAboveThresholdIsRendered(int level) {
            SessionLogEntry entry = entry("sql", level);

            logger().log(entry);

            verify(entry).hasException();
        }

        @ParameterizedTest(name = "level {0} would map to SLF4J trace")
        @CsvSource({"0", "1"})
        @DisplayName("SUSPECTED BUG: an ALL/FINEST message is dropped without a word when SLF4J TRACE is off")
        void allAndFinestNeedTraceEnabled(int level) {
            // the EclipseLink threshold for this category is opened completely, so the only thing left in
            // the way is the SLF4J trace gate. slf4j-simple is pinned to info for these tests, so nothing
            // is emitted and, notably, the caller gets no indication that its FINEST output vanished.
            SLF4JLogger logger = logger();
            logger.setLevel(ALL, "sql");
            assertTrue(logger.shouldLog(level, "sql"));
            SessionLogEntry entry = entry("sql", level);

            assertDoesNotThrow(() -> logger.log(entry));

            verify(entry).getLevel();
            verify(entry, never()).hasException();
        }

        @ParameterizedTest(name = "level {0} would map to SLF4J debug")
        @CsvSource({"2", "3"})
        @DisplayName("a FINER/FINE message is dropped when SLF4J DEBUG is off")
        void finerAndFineNeedDebugEnabled(int level) {
            SLF4JLogger logger = logger();
            logger.setLevel(ALL, "query");
            assertTrue(logger.shouldLog(level, "query"));
            SessionLogEntry entry = entry("query", level);

            assertDoesNotThrow(() -> logger.log(entry));

            verify(entry).getLevel();
            verify(entry, never()).hasException();
        }

        @ParameterizedTest(name = "level {0} maps to SLF4J info/warn/error")
        @CsvSource({"4", "5", "6", "7"})
        @DisplayName("CONFIG, INFO, WARNING and SEVERE all reach the SLF4J call with the pinned binding")
        void visibleLevelsReachSlf4j(int level) {
            SLF4JLogger logger = logger();
            logger.setLevel(ALL, "sql");
            SessionLogEntry entry = entry("sql", level);

            logger.log(entry);

            verify(entry).hasException();
        }

        @Test
        @DisplayName("SUSPECTED BUG: setLevel(int) opens only the ALL slot, every category keeps its own level")
        void setLevelOnlyChangesTheDefaultSlot() {
            // This is the trap the bridge sets for its own users: after setLevel(ALL) a SQL FINE message is
            // still suppressed, because log() consults the SQL slot, which setLevel(int) never writes.
            SLF4JLogger logger = logger();
            logger.setLevel(ALL);

            assertTrue(logger.shouldLog(FINE), "the ALL slot is wide open");
            assertFalse(logger.shouldLog(FINE, "sql"), "the SQL slot is still at INFO");

            SessionLogEntry entry = entry("sql", FINE);
            logger.log(entry);

            verify(entry, never()).hasException();
        }

        @Test
        @DisplayName("SUSPECTED BUG: an OFF-level message passes the threshold and is then silently discarded")
        void offLevelMessagesAreRenderedThenDiscarded() {
            // shouldLog(OFF) is true for an OFF threshold, so doLog() runs, but doLogSLF4J has no branch
            // for LogLevel.OFF and the message is never handed to SLF4J at all.
            SLF4JLogger logger = logger();
            logger.setLevel(OFF, "sql");
            assertTrue(logger.shouldLog(OFF, "sql"));
            SessionLogEntry entry = entry("sql", OFF);

            assertDoesNotThrow(() -> logger.log(entry));

            verify(entry).hasException();
        }

        @Test
        @DisplayName("a message without an exception is rendered through the EclipseLink formatter")
        void messageWithoutExceptionIsFormatted() {
            SessionLogEntry entry = entry("sql", SEVERE);
            when(entry.hasException()).thenReturn(false);

            logger().log(entry);

            // AbstractSessionLog#formatMessage reads the entry's message
            verify(entry).getMessage();
            verify(entry, never()).getException();
        }

        @Test
        @DisplayName("with an exception and the default no-stack setting, only the exception is used")
        void exceptionWithoutStackUsesItsToString() {
            SLF4JLogger logger = logger();
            assertFalse(logger.shouldLogExceptionStackTrace(), "EclipseLink's default is not to log the stack");
            SessionLogEntry entry = entry("sql", SEVERE);
            when(entry.hasException()).thenReturn(true);
            when(entry.getException()).thenReturn(new IllegalStateException("kaboom"));

            logger.log(entry);

            verify(entry).getException();
            // the message is NOT formatted in this branch; the exception's toString is logged instead
            verify(entry, never()).getMessage();
        }

        @Test
        @DisplayName("with an exception and stack tracing enabled, the entry is formatted as well")
        void exceptionWithStackIsFormatted() {
            SLF4JLogger logger = logger();
            logger.setShouldLogExceptionStackTrace(true);
            assertTrue(logger.shouldLogExceptionStackTrace());
            SessionLogEntry entry = entry("sql", SEVERE);
            when(entry.hasException()).thenReturn(true);
            when(entry.getException()).thenReturn(new IllegalStateException("kaboom"));

            assertDoesNotThrow(() -> logger.log(entry));

            verify(entry).getException();
            verify(entry).getMessage();
        }

        @Test
        @DisplayName("a category threshold is applied to its own category only")
        void perCategoryThresholdsAreAppliedPerEntry() {
            SLF4JLogger logger = logger();
            logger.setLevel(SEVERE, "sql");
            logger.setLevel(ALL, "query");

            SessionLogEntry sqlEntry = entry("sql", INFO);
            SessionLogEntry queryEntry = entry("query", INFO);

            logger.log(sqlEntry);
            logger.log(queryEntry);

            // sql is held to SEVERE, so the INFO record never reaches SLF4J ...
            verify(sqlEntry, never()).hasException();
            // ... while query is wide open and does reach it
            verify(queryEntry).hasException();
        }

        @Test
        @DisplayName("logging the same entry twice is safe, the bridge keeps no per-entry state")
        void repeatedLoggingIsSafe() {
            SLF4JLogger logger = logger();
            SessionLogEntry entry = entry("sql", WARNING);

            logger.log(entry);
            logger.log(entry);

            verify(entry, org.mockito.Mockito.times(2)).hasException();
        }

        @Test
        @DisplayName("the level is narrowed to a byte internally, which can silently drop a message")
        void hugeMessageLevelIsTruncatedToAByteAndDropped() {
            // The SQL slot is opened completely so the byte-truncated level is what decides: (byte) 256
            // is 0, i.e. LogLevel.ALL, which then needs SLF4J TRACE and is therefore dropped.
            SLF4JLogger logger = logger();
            logger.setLevel(ALL, "sql");
            SessionLogEntry wrapped = entry("sql", 256);
            when(wrapped.hasException()).thenReturn(false);

            assertDoesNotThrow(() -> logger.log(wrapped));

            verify(wrapped).getLevel();
            verify(wrapped, never()).hasException();
        }
    }

    @Nested
    @DisplayName("type contract")
    class TypeContract {

        @Test
        @DisplayName("the logLevels field is private final, which is why the constructor must size it")
        void logLevelsIsPrivateFinal() throws Exception {
            Field field = SLF4JLogger.class.getDeclaredField("logLevels");
            assertEquals(LogLevel[].class, field.getType());
            assertTrue(Modifier.isPrivate(field.getModifiers()));
            assertTrue(Modifier.isFinal(field.getModifiers()));
            assertNotNull(field);
        }

        @Test
        @DisplayName("the public surface overrides the SessionLog contract it is plugged into")
        void overridesTheSessionLogContract() throws Exception {
            for (String method : new String[]{"getLevel", "setLevel", "shouldLog", "log"}) {
                boolean declared = Arrays.stream(SLF4JLogger.class.getDeclaredMethods())
                        .anyMatch(m -> m.getName().equals(method));
                assertTrue(declared, "SLF4JLogger must declare " + method);
            }
        }

        @Test
        @DisplayName("the bridge itself never throws while logging")
        void loggingNeverThrows() {
            SLF4JLogger logger = logger();
            for (LogCategory category : LogCategory.values()) {
                for (int level = ALL; level <= OFF; level++) {
                    int current = level;
                    assertDoesNotThrow(() -> logger.log(entry(category.getName(), current)),
                            category.getName() + " @ " + current);
                }
            }
        }
    }
}
