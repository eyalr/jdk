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
 * @summary Verify that G1 full and concurrent collections preserve objects separated by long gaps in the mark bitmap
 * @requires vm.gc.G1
 * @library /test/lib
 * @build jdk.test.whitebox.WhiteBox
 * @run driver jdk.test.lib.helpers.ClassFileInstaller jdk.test.whitebox.WhiteBox
 * @run main/othervm -Xbootclasspath/a:. -XX:+UnlockDiagnosticVMOptions -XX:+WhiteBoxAPI
 *                   -XX:+UseG1GC -Xms96m -Xmx96m -XX:G1HeapRegionSize=1m -XX:ParallelGCThreads=2
 *                   -XX:+VerifyBeforeGC -XX:+VerifyAfterGC gc.g1.TestG1SparseMarkBitmap
 */

import jdk.test.whitebox.WhiteBox;

public class TestG1SparseMarkBitmap {
    private static final WhiteBox WB = WhiteBox.getWhiteBox();
    private static final int COUNT = 512;
    private static final int[] GAPS = { 0, 512, 4096, 8192, 16384, 32768, 65536 };

    private static byte[][] prepare(int pass) {
        byte[][] live = new byte[COUNT][];
        byte[][] dead = new byte[COUNT][];
        for (int i = 0; i < COUNT; i++) {
            int gap = GAPS[(pass + i) % GAPS.length];
            dead[i] = new byte[gap + (i & 127)];
            byte[] data = new byte[33 + (i & 255)];
            data[0] = (byte) (i + pass);
            data[data.length - 1] = (byte) (i >>> 8);
            live[i] = data;
        }
        // Retain the gaps through promotion, then drop them all at once.
        WB.fullGC();
        java.lang.ref.Reference.reachabilityFence(dead);
        return live;
    }

    public static void main(String[] args) {
        for (int pass = 0; pass < 6; pass++) {
            byte[][] live = prepare(pass);
            if (pass < 3) {
                WB.fullGC();
            } else {
                WB.g1RunConcurrentGC();
            }
            for (int i = 0; i < COUNT; i++) {
                byte[] data = live[i];
                if (data.length != 33 + (i & 255) || data[0] != (byte) (i + pass)
                        || data[data.length - 1] != (byte) (i >>> 8)) {
                    throw new AssertionError("Corrupted object " + i + " on pass " + pass);
                }
            }
        }
    }
}
