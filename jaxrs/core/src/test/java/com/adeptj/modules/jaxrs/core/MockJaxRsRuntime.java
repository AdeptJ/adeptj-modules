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

package com.adeptj.modules.jaxrs.core;

import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import org.mockito.Answers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Test-only support for the parts of {@code jakarta.ws.rs} that are backed by a
 * {@link RuntimeDelegate}.
 *
 * <p>{@link Response#status(int)} and friends, and even the static initialization of
 * {@link NewCookie}, require a JAX-RS runtime. Installing the RESTEasy runtime in a unit test would mean
 * booting a server, so instead a mocked delegate is installed: it hands out one mocked, self returning
 * {@link Response.ResponseBuilder}. Tests can then assert exactly which status, headers and cookies the
 * production code asked for.</p>
 */
public final class MockJaxRsRuntime {

    private MockJaxRsRuntime() {
    }

    /**
     * Installs a mocked {@link RuntimeDelegate} that only satisfies the lookups the {@code jakarta.ws.rs}
     * classes perform; used by tests that never build a {@link Response}.
     */
    public static void install() {
        delegate(mock(Response.ResponseBuilder.class,
                withSettings().lenient().defaultAnswer(Answers.RETURNS_SELF)));
    }

    /**
     * Installs a mocked {@link RuntimeDelegate} whose {@code createResponseBuilder()} returns the given
     * builder and whose {@code build()} produces {@code built}.
     */
    public static Response.ResponseBuilder install(Response built) {
        Response.ResponseBuilder builder = mock(Response.ResponseBuilder.class,
                withSettings().lenient().defaultAnswer(Answers.RETURNS_SELF));
        when(builder.build()).thenReturn(built);
        delegate(builder);
        return builder;
    }

    @SuppressWarnings("unchecked")
    private static void delegate(Response.ResponseBuilder builder) {
        RuntimeDelegate delegate = mock(RuntimeDelegate.class, withSettings().lenient());
        when(delegate.createResponseBuilder()).thenReturn(builder);
        // NewCookie's class initializer resolves a header delegate; returning a mock keeps that class usable.
        when(delegate.createHeaderDelegate(any())).thenReturn(mock(RuntimeDelegate.HeaderDelegate.class));
        RuntimeDelegate.setInstance(delegate);
    }

    /**
     * A {@link Response} stand-in reporting the given status code.
     */
    public static Response response(int status) {
        Response response = mock(Response.class, withSettings().lenient());
        when(response.getStatus()).thenReturn(status);
        return response;
    }

    /**
     * Must be called by every test class that installed a delegate, otherwise the JVM wide delegate would
     * leak into unrelated tests.
     */
    public static void uninstall() {
        RuntimeDelegate.setInstance(null);
    }
}
