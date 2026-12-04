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

package com.adeptj.modules.commons.logging.support;

import org.slf4j.ILoggerFactory;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Hands out the {@link RecordingLogger}s of this test run and gives the tests a way back to the
 * instances the classes under test obtained from SLF4J.
 *
 * <p>SLF4J creates the logger a class grabs in a {@code static final} field exactly once, and the
 * tests need that very instance, so the factory is a singleton keyed by logger name.</p>
 *
 * @author Rakesh Kumar, AdeptJ
 */
public final class RecordingLoggerFactory implements ILoggerFactory {

    private static final RecordingLoggerFactory INSTANCE = new RecordingLoggerFactory();

    private final ConcurrentMap<String, RecordingLogger> loggers = new ConcurrentHashMap<>();

    private RecordingLoggerFactory() {
    }

    public static RecordingLoggerFactory getInstance() {
        return INSTANCE;
    }

    /**
     * The recording logger of the given name, created on first use, exactly as
     * {@code LoggerFactory.getLogger(String)} would.
     */
    public static RecordingLogger forName(String name) {
        return INSTANCE.recordingLogger(name);
    }

    @Override
    public RecordingLogger getLogger(String name) {
        return this.loggers.computeIfAbsent(name, RecordingLogger::new);
    }

    public RecordingLogger recordingLogger(String name) {
        return getLogger(name);
    }

    /**
     * Every name a logger was requested for, useful to assert which logger a class decided to use.
     */
    public static Set<String> loggerNames() {
        return INSTANCE.knownLoggerNames();
    }

    public Set<String> knownLoggerNames() {
        return Set.copyOf(this.loggers.keySet());
    }

    /**
     * Drops the recordings of every logger, keeping the instances alive.
     */
    public void resetAll() {
        this.loggers.values().forEach(RecordingLogger::reset);
    }
}
