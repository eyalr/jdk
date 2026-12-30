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
 * @summary Check old array references across G1 card boundaries and changes in slot density
 * @requires vm.gc.G1
 * @library /test/lib
 * @build jdk.test.whitebox.WhiteBox
 * @run driver jdk.test.lib.helpers.ClassFileInstaller jdk.test.whitebox.WhiteBox
 * @run main/othervm -Xbootclasspath/a:. -XX:+UnlockDiagnosticVMOptions -XX:+WhiteBoxAPI
 *                   -XX:+UseG1GC -Xms96m -Xmx96m -XX:G1HeapRegionSize=1m -XX:ParallelGCThreads=2
 *                   -XX:-UseDynamicNumberOfGCThreads -XX:+VerifyAfterGC gc.g1.TestG1SparseReferenceArray
 */

import jdk.test.whitebox.WhiteBox;

public class TestG1SparseReferenceArray {
    private static final WhiteBox WB = WhiteBox.getWhiteBox();

    private static class Value {
        final int id;

        Value(int id) {
            this.id = id;
        }
    }

    private static boolean populated(int i, int length, int pass) {
        // The final group is partial. Also exercise every lane of the first group.
        if (i == length - 1 || i == pass) {
            return true;
        }
        int lane = i & 15;
        int group = i >>> 4;
        return switch (pass) {
            case 0 -> (group & (1 << lane)) != 0;
            case 1 -> true;
            case 2 -> (i & 1) == 0;
            case 3 -> (i & 127) == 0 || (i & 127) == 127;
            default -> (group & 7) == 0 && lane == ((group >>> 3) & 15);
        };
    }

    private static void fill(Value[] a, int pass) {
        Value[] values = new Value[257];
        for (int i = 0; i < values.length; i++) {
            values[i] = new Value(257 * pass + i);
        }
        for (int i = 0; i < a.length; i++) {
            a[i] = populated(i, a.length, pass) ? values[i % 257] : null;
        }
    }

    private static void verify(Value[] a, int pass) {
        for (int i = 0; i < a.length; i++) {
            int id = a[i] == null ? -1 : a[i].id;
            int expected = populated(i, a.length, pass) ? 257 * pass + i % 257 : -1;
            if (id != expected) {
                throw new AssertionError("Unexpected value at " + i + " on pass " + pass);
            }
        }
    }

    public static void main(String[] args) {
        Value[] a = new Value[(1 << 20) + 13];
        WB.fullGC();
        if (!WB.isObjectInOldGen(a)) {
            throw new AssertionError("Expected an old reference array");
        }
        for (int pass = 0; pass < 5; pass++) {
            fill(a, pass);
            WB.youngGC();
            verify(a, pass);
            // Promote the values so the same array is their only strong
            // reference during concurrent marking.
            WB.fullGC();
            WB.g1RunConcurrentGC();
            verify(a, pass);
        }
    }
}
