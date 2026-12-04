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

import org.osgi.framework.Bundle;
import org.osgi.framework.ServiceReference;
import org.osgi.service.log.LogEntry;
import org.osgi.service.log.LogLevel;

import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * A {@link LogEntry} that remembers which of its methods were called and how often.
 *
 * <p>Mockito cannot stub {@code toString()} and the DEBUG branch of
 * {@code com.adeptj.modules.commons.logging.LogEntryConsumer} logs exactly
 * {@code entry.toString()}, so a hand written double is needed to see what that branch produces.
 * The counters do the rest of the job: they prove which parts of an entry a listener even looks
 * at.</p>
 *
 * @author Rakesh Kumar, AdeptJ
 */
@SuppressWarnings("deprecation")
public final class StubLogEntry implements LogEntry {

    private final ConcurrentMap<String, Integer> calls = new ConcurrentHashMap<>();

    private final Deque<String> callOrder = new ConcurrentLinkedDeque<>();

    private final LogLevel logLevel;

    private final String message;

    private final Throwable exception;

    private final String loggerName;

    private final String representation;

    /**
     * @param logLevel      the level the entry was logged at
     * @param message       the human readable message
     * @param exception     the exception of the entry, may be {@code null}
     * @param representation the value {@link #toString()} returns
     */
    public StubLogEntry(LogLevel logLevel, String message, Throwable exception, String representation) {
        this.logLevel = logLevel;
        this.message = message;
        this.exception = exception;
        this.loggerName = "com.adeptj.modules.commons.logging.stub";
        this.representation = representation;
    }

    /**
     * How often the given method was called, {@code 0} if never.
     */
    public int timesCalled(String method) {
        return this.calls.getOrDefault(method, 0);
    }

    /**
     * The methods called, in order.
     */
    public String callOrder() {
        return String.join(",", this.callOrder);
    }

    private void called(String method) {
        this.calls.merge(method, 1, Integer::sum);
        this.callOrder.add(method);
    }

    @Override
    public String toString() {
        called("toString");
        return this.representation;
    }

    @Override
    public LogLevel getLogLevel() {
        called("getLogLevel");
        return this.logLevel;
    }

    @Override
    public String getMessage() {
        called("getMessage");
        return this.message;
    }

    @Override
    public Throwable getException() {
        called("getException");
        return this.exception;
    }

    @Override
    public String getLoggerName() {
        called("getLoggerName");
        return this.loggerName;
    }

    @Override
    public int getLevel() {
        called("getLevel");
        return this.logLevel == null ? -1 : this.logLevel.ordinal();
    }

    @Override
    public Bundle getBundle() {
        called("getBundle");
        return null;
    }

    @Override
    public ServiceReference<?> getServiceReference() {
        called("getServiceReference");
        return null;
    }

    @Override
    public long getTime() {
        called("getTime");
        return 1_700_000_000_000L;
    }

    @Override
    public long getSequence() {
        called("getSequence");
        return 42L;
    }

    @Override
    public String getThreadInfo() {
        called("getThreadInfo");
        return "main|1";
    }

    @Override
    public StackTraceElement getLocation() {
        called("getLocation");
        return new StackTraceElement("com.adeptj.modules.commons.logging.Stub", "logged", "Stub.java", 1);
    }

    /**
     * The recording of a call, exposed for assertions that want the values instead of a mock.
     */
    public Map<String, Integer> callCounts() {
        return Map.copyOf(this.calls);
    }
}
