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

import org.slf4j.event.Level;
import org.slf4j.helpers.LegacyAbstractLogger;
import org.slf4j.Marker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * An {@code org.slf4j.Logger} that records every logging call instead of writing it somewhere.
 *
 * <p>Everything the tests need to know about a call arrives in
 * {@link #handleNormalizedLoggingCall(Level, Marker, String, Object[], Throwable)}: all the
 * {@code Logger} overloads of {@code org.slf4j.helpers.AbstractLogger} funnel into it, so a single
 * implementation sees the whole traffic of the class under test.</p>
 *
 * <p>Levels follow the usual threshold semantics. The default threshold is {@link Level#INFO}, which
 * mirrors the default of every real backend and is the reason the DEBUG branch of
 * {@code LogEntryConsumer} normally stays silent; {@link #setThreshold(Level)} opens it up.</p>
 *
 * @author Rakesh Kumar, AdeptJ
 */
public final class RecordingLogger extends LegacyAbstractLogger {

    private static final long serialVersionUID = 1L;

    /**
     * One logging call as the class under test made it.
     *
     * @param level     the level the call was made at
     * @param marker     the marker, {@code null} for the calls without one
     * @param message    the message, unformatted
     * @param arguments  the formatting arguments, never {@code null}
     * @param throwable  the exception that was passed, may be {@code null}
     */
    public record Event(Level level, Marker marker, String message, List<Object> arguments, Throwable throwable) {

        /**
         * The single argument many overloads pass, or {@code null} when there was none.
         */
        public Object argument() {
            return this.arguments.isEmpty() ? null : this.arguments.get(0);
        }
    }

    private final List<Event> events = Collections.synchronizedList(new ArrayList<>());

    private volatile Level threshold;

    RecordingLogger(String name) {
        this.name = name;
        this.threshold = Level.INFO;
    }

    /**
     * Everything recorded so far, in call order.
     */
    public List<Event> events() {
        synchronized (this.events) {
            return List.copyOf(this.events);
        }
    }

    /**
     * The most recent recording, or {@code null} if nothing was recorded.
     */
    public Event lastEvent() {
        List<Event> recorded = events();
        return recorded.isEmpty() ? null : recorded.get(recorded.size() - 1);
    }

    /**
     * Drops all recordings and puts the threshold back to {@link Level#INFO}.
     */
    public void reset() {
        this.events.clear();
        this.threshold = Level.INFO;
    }

    public Level threshold() {
        return this.threshold;
    }

    public void setThreshold(Level threshold) {
        this.threshold = Objects.requireNonNull(threshold, "threshold");
    }

    @Override
    public boolean isTraceEnabled() {
        return enabledFor(Level.TRACE);
    }

    @Override
    public boolean isDebugEnabled() {
        return enabledFor(Level.DEBUG);
    }

    @Override
    public boolean isInfoEnabled() {
        return enabledFor(Level.INFO);
    }

    @Override
    public boolean isWarnEnabled() {
        return enabledFor(Level.WARN);
    }

    @Override
    public boolean isErrorEnabled() {
        return enabledFor(Level.ERROR);
    }

    @Override
    protected String getFullyQualifiedCallerName() {
        return RecordingLogger.class.getName();
    }

    @Override
    protected void handleNormalizedLoggingCall(Level level, Marker marker, String messagePattern,
                                               Object[] arguments, Throwable throwable) {
        this.events.add(new Event(level, marker, messagePattern,
                arguments == null ? List.of() : List.of(arguments), throwable));
    }

    /**
     * {@code org.slf4j.event.Level} is declared from ERROR down to TRACE, so the smaller ordinal is
     * the more severe level: a threshold enables everything at or above it.
     */
    private boolean enabledFor(Level level) {
        return level.ordinal() <= this.threshold.ordinal();
    }
}
