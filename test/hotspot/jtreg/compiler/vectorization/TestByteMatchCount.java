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

/*
 * @test
 * @summary Check C2 byte-match counts, including sparse matches and scalar tails
 * @requires vm.compiler2.enabled
 * @run main/othervm -Xbatch -XX:CompileCommand=dontinline,compiler.vectorization.TestByteMatchCount::count*
 *                   compiler.vectorization.TestByteMatchCount
 */

package compiler.vectorization;

import java.util.Arrays;
import java.util.Random;

public class TestByteMatchCount {
    static int countIf(byte[] a, int from, int to, int sum) {
        for (int i = from; i < to; i++) {
            if (a[i] == 10) {
                sum++;
            }
        }
        return sum;
    }

    static int countTernary(byte[] a, int from, int to, int sum) {
        for (int i = from; i < to; i++) {
            sum += a[i] == -128 ? 1 : 0;
        }
        return sum;
    }

    static int countSparse(byte[] a, int from, int to) {
        int sum = 0;
        for (int i = from; i < to; i++) {
            if (a[i] == 127) {
                sum++;
            }
        }
        return sum;
    }

    static int countInt(byte[] a, int from, int to, int value) {
        int sum = 0;
        for (int i = from; i < to; i++) {
            sum += a[i] == value ? 1 : 0;
        }
        return sum;
    }

    static int countPrefix(byte[] a, int[] prefix, int to) {
        int sum = 0;
        for (int i = 0; i < to; i++) {
            if (a[i] == 10) {
                sum++;
            }
            prefix[i] = sum;
        }
        return sum;
    }

    static void check(int actual, int expected) {
        if (actual != expected) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        byte[] a = new byte[1088];
        int[] prefix = new int[a.length];
        int[] targets = {10, -128, 127, 266, 128, -129, Integer.MIN_VALUE, Integer.MAX_VALUE};
        Random random = new Random(12345);
        for (int pass = 0; pass < 64; pass++) {
            random.nextBytes(a);
            for (int i = 0; i < a.length; i++) {
                if (i % 4 == 0) {
                    a[i] = 10;
                } else if (i % 4 == 1) {
                    a[i] = -128;
                } else if (i % 97 == 0) {
                    a[i] = 127;
                }
            }
            if (pass >= 60) {
                Arrays.fill(a, (byte) (pass == 63 ? 0 : targets[pass - 60]));
            }
            int from = pass;
            int seed = Integer.MAX_VALUE - pass;
            int value = targets[pass % targets.length];
            int positive = seed;
            int negative = seed;
            int sparse = 0;
            int matches = 0;
            for (int to = from; to <= a.length; to++) {
                check(countIf(a, from, to, seed), positive);
                check(countTernary(a, from, to, seed), negative);
                check(countSparse(a, from, to), sparse);
                check(countInt(a, from, to, value), matches);
                if (to < a.length) {
                    positive += a[to] == 10 ? 1 : 0;
                    negative += a[to] == -128 ? 1 : 0;
                    sparse += a[to] == 127 ? 1 : 0;
                    matches += a[to] == value ? 1 : 0;
                }
                int total = countPrefix(a, prefix, to);
                int expected = 0;
                for (int i = 0; i < to; i++) {
                    expected += a[i] == 10 ? 1 : 0;
                    check(prefix[i], expected);
                }
                check(total, expected);
            }
        }
        check(countIf(null, 1, 0, 19), 19);
        try {
            countIf(null, 0, 1024, 0);
            throw new AssertionError("Missing null check");
        } catch (NullPointerException expected) {}
        try {
            countTernary(a, 1, a.length + 1, 0);
            throw new AssertionError("Missing bounds check");
        } catch (ArrayIndexOutOfBoundsException expected) {}
    }
}
