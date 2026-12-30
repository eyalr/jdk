/*
 * Copyright (c) 2026, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */

package gc.g1;

/*
 * @test
 * @summary Check that G1 retains old references overwritten by arraycopy during concurrent marking
 * @requires vm.gc.G1
 * @library /test/lib
 * @build jdk.test.whitebox.WhiteBox
 * @run driver jdk.test.lib.helpers.ClassFileInstaller jdk.test.whitebox.WhiteBox
 * @run main/othervm -Xbootclasspath/a:. -XX:+UnlockDiagnosticVMOptions -XX:+WhiteBoxAPI
 *                   -XX:+UseG1GC -Xms96m -Xmx96m -XX:G1HeapRegionSize=1m -XX:ParallelGCThreads=2
 *                   -XX:+VerifyBeforeGC -XX:+VerifyAfterGC gc.g1.TestG1SATBArrayOverwrite
 */

import java.lang.ref.WeakReference;
import jdk.test.whitebox.WhiteBox;

public class TestG1SATBArrayOverwrite {
    private static final WhiteBox WB = WhiteBox.getWhiteBox();
    private static final Object[] ARRAY = new Object[65539];
    private static final WeakReference<?>[] REFS = new WeakReference<?>[512];

    private static void prepare() {
        for (int i = 0; i < REFS.length; ++i) {
            Object value = new Object();
            ARRAY[127 * i] = value;
            REFS[i] = new WeakReference<>(value);
        }
        WB.fullGC();
    }

    private static void overwrite() {
        Object young = new Object();
        for (int i = 0; i < ARRAY.length; ++i) {
            if (i % 127 != 0 || i / 127 >= REFS.length) {
                ARRAY[i] = young;
            }
        }
        // SATB is now responsible for retaining the old objects in the snapshot.
        System.arraycopy(new Object[ARRAY.length], 0, ARRAY, 0, ARRAY.length);
    }

    private static void check(boolean cleared) {
        for (int i = 0; i < REFS.length; ++i) {
            if (REFS[i].refersTo(null) != cleared) {
                throw new AssertionError("Unexpected liveness for reference " + i);
            }
        }
    }

    public static void main(String[] args) {
        prepare();
        WB.concurrentGCAcquireControl();
        try {
            WB.concurrentGCRunTo(WB.AFTER_MARKING_STARTED);
            overwrite();
            WB.concurrentGCRunToIdle();
        } finally {
            WB.concurrentGCReleaseControl();
        }
        check(false);
        WB.g1RunConcurrentGC();
        check(true);
    }
}
