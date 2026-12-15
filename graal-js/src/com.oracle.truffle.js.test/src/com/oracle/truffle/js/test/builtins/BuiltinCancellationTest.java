/*
 * Copyright (c) 2026, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * The Universal Permissive License (UPL), Version 1.0
 *
 * Subject to the condition set forth below, permission is hereby granted to any
 * person obtaining a copy of this software, associated documentation and/or
 * data (collectively the "Software"), free of charge and under any and all
 * copyright rights in the Software, and any and all patent rights owned or
 * freely licensable by each licensor hereunder covering either (i) the
 * unmodified Software as contributed to or provided by such licensor, or (ii)
 * the Larger Works (as defined below), to deal in both
 *
 * (a) the Software, and
 *
 * (b) any piece of software and/or hardware listed in the lrgrwrks.txt file if
 * one is included with the Software each a "Larger Work" to which the Software
 * is contributed by such licensors),
 *
 * without restriction, including without limitation the rights to copy, create
 * derivative works of, display, perform, and distribute the Software and make,
 * use, sell, offer for sale, import, export, have made, and have sold the
 * Software and the Larger Work(s), and to sublicense the foregoing rights on
 * either these or other terms.
 *
 * This license is subject to the following condition:
 *
 * The above copyright notice and either this complete permission notice or at a
 * minimum a reference to the UPL must be included in all copies or substantial
 * portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.oracle.truffle.js.test.builtins;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.PolyglotException;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.oracle.truffle.js.test.JSTest;

/**
 * Tests that built-ins looping over the keys or indices of an object can be cancelled while they
 * run.
 */
public class BuiltinCancellationTest {

    private static final long CANCEL_AFTER_MS = 100;
    private static final long MAX_CANCEL_DELAY_MS = 1000;

    private static ScheduledExecutorService timer;

    @BeforeClass
    public static void startTimer() {
        timer = Executors.newSingleThreadScheduledExecutor();
    }

    @AfterClass
    public static void stopTimer() {
        timer.shutdownNow();
    }

    /**
     * Runs the code twice: the first run takes the uncached paths, the second one the specialized
     * paths, which are the ones a long-running application uses.
     */
    private static void assertCancelledQuickly(String code) {
        cancelAndMeasure(code);
        long delayMs = cancelAndMeasure(code);
        assertTrue(code + " was cancelled after " + delayMs + " ms", delayMs < MAX_CANCEL_DELAY_MS);
    }

    private static long cancelAndMeasure(String code) {
        AtomicLong closedAt = new AtomicLong();
        // The timer closes the context; closing it again here would throw while it is being cancelled.
        Context context = JSTest.newContextBuilder().build();
        timer.schedule(() -> {
            closedAt.set(System.nanoTime());
            context.close(true);
        }, CANCEL_AFTER_MS, TimeUnit.MILLISECONDS);
        try {
            context.eval("js", code);
            fail("expected cancellation: " + code);
        } catch (PolyglotException e) {
            assertTrue(code + ": " + e, e.isCancelled());
        }
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - closedAt.get());
    }

    @Test
    public void indexOfArrayLike() {
        assertCancelledQuickly("Array.prototype.indexOf.call({length: 3e8}, 1)");
    }

    @Test
    public void lastIndexOfArrayLike() {
        assertCancelledQuickly("Array.prototype.lastIndexOf.call({length: 3e8}, 1)");
    }

    @Test
    public void forEachArrayLike() {
        assertCancelledQuickly("Array.prototype.forEach.call({length: 3e8}, function () {})");
    }

    @Test
    public void arrayFromArrayLike() {
        assertCancelledQuickly("Array.from({length: 1e8}).length");
    }

    @Test
    public void objectKeysOfString() {
        assertCancelledQuickly("var s = 'x'.repeat(3e7); while (true) Object.keys(s);");
    }

    @Test
    public void objectSpread() {
        assertCancelledQuickly("var a = new Array(2e6).fill(0); while (true) ({...a});");
    }

    @Test
    public void getOwnPropertyDescriptors() {
        assertCancelledQuickly("var a = new Array(2e6).fill(0); while (true) Object.getOwnPropertyDescriptors(a);");
    }

    @Test
    public void objectAssign() {
        assertCancelledQuickly("var a = new Array(1e7).fill(0); while (true) Object.assign({}, a);");
    }
}
