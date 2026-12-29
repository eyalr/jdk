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
 * @summary Check byte ranges, sets, multiple counts, overflow and tails after long-loop training
 * @requires vm.compiler2.enabled
 * @run main/othervm -Xbatch -XX:CompileCommand=dontinline,compiler.vectorization.TestByteClasses::count*
 *                   compiler.vectorization.TestByteClasses
 */

package compiler.vectorization;

import java.util.Arrays;
import java.util.Random;

public class TestByteClasses {
    static int countDigits(byte[] a, int from, int to, int count) {
        for (int i = from; i < to; i++) {
            if (a[i] >= '0' && a[i] <= '9') {
                count++;
            }
        }
        return count;
    }

    static int countOutside(byte[] a, int from, int to) {
        int count = 0;
        for (int i = from; i < to; i++) {
            count += a[i] < -91 || a[i] > 33 ? 1 : 0;
        }
        return count;
    }

    static int countUnsigned(byte[] a, int from, int to) {
        int count = 0;
        for (int i = from; i < to; i++) {
            if ((a[i] & 255) >= 192) {
                count++;
            }
        }
        return count;
    }

    static int countSet(byte[] a, int from, int to) {
        int count = 0;
        for (int i = from; i < to; i++) {
            byte c = a[i];
            if (c == -128 || c == 0 || c == 10 || c == 127) {
                count++;
            }
        }
        return count;
    }

    static int countEither(byte[] a, int from, int to, byte x, byte y) {
        int count = 0;
        for (int i = from; i < to; i++) {
            if (a[i] == x || a[i] == y) {
                count++;
            }
        }
        return count;
    }

    static long countTwo(byte[] a, int from, int to, int lines, int spaces) {
        for (int i = from; i < to; i++) {
            byte c = a[i];
            if (c == 10) {
                lines++;
            }
            if (c == 32) {
                spaces++;
            }
        }
        return ((long)lines << 32) | (spaces & 0xffff_ffffL);
    }

    static int countMixed(byte[] a, int from, int to) {
        int count = 0;
        for (int i = from; i < to; i++) {
            int c = a[i];
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                count++;
            }
        }
        return count;
    }

    static int countWithStore(byte[] a, int from, int to, int[] output) {
        int count = 0;
        for (int i = from; i < to; i++) {
            if (a[i] == 10 || a[i] == 32) {
                output[i] = ++count;
            }
        }
        return count;
    }

    // The upper bound of this unsigned interval exceeds the signed byte
    // domain. A wrapping byte subtraction would also count negative bytes.
    static int countWideRange(byte[] a, int from, int to) {
        int count = 0;
        for (int i = from; i < to; i++) {
            if (Integer.compareUnsigned(a[i] - 100, 64) < 0) {
                count++;
            }
        }
        return count;
    }

    // Adjacent loads from two different tests must not become one shared load.
    static int countNeighbors(byte[] a, int from, int to) {
        int count = 0;
        for (int i = from; i < to - 1; i++) {
            if (a[i] == 10 || a[i + 1] == 32) {
                count++;
            }
        }
        return count;
    }

    static void check(long actual, long expected) {
        if (actual != expected) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        Random random = new Random(427178);
        byte[] a = new byte[4160];
        int[] output = new int[a.length];
        int[] hist = new int[256];
        for (int trial = 0; trial < 12000; trial++) {
            int from = trial & 63;
            int n = trial < 4096 ? 4096 - (trial & 255) : (trial & 511);
            int to = from + n;
            if (trial >= 4096 && (trial & 512) == 0) {
                Arrays.fill(a, (byte)(trial >> 1));
            } else {
                random.nextBytes(a);
            }
            int start = (trial & 1) == 0 ? Integer.MAX_VALUE - 2 : random.nextInt();
            Arrays.fill(hist, 0);
            Arrays.fill(output, 0);
            for (int i = from; i < to; i++) {
                hist[a[i] & 255]++;
            }
            int digits = 0;
            int outside = 0;
            int letters = 0;
            int high = 0;
            int wide = 0;
            for (int c = 0; c < 256; c++) {
                if (c >= '0' && c <= '9') {
                    digits += hist[c];
                }
                if ((byte)c < -91 || (byte)c > 33) {
                    outside += hist[c];
                }
                if ((c | 32) >= 'a' && (c | 32) <= 'z') {
                    letters += hist[c];
                }
                if (c >= 192) {
                    high += hist[c];
                }
                if ((byte)c >= 100) {
                    wide += hist[c];
                }
            }
            byte x = (byte)random.nextInt();
            byte y = trial % 3 == 0 ? x : (byte)random.nextInt();
            check(countDigits(a, from, to, start), start + digits);
            check(countOutside(a, from, to), outside);
            check(countUnsigned(a, from, to), high);
            check(countSet(a, from, to), hist[128] + hist[0] + hist[10] + hist[127]);
            check(countEither(a, from, to, x, y), hist[x & 255] + (x == y ? 0 : hist[y & 255]));
            check(countMixed(a, from, to), letters);
            check(countWideRange(a, from, to), wide);
            int neighbors = 0;
            for (int i = from + 1; i < to; i++) {
                neighbors += (a[i - 1] == 10 | a[i] == 32) ? 1 : 0;
            }
            check(countNeighbors(a, from, to), neighbors);
            int lines = start + hist[10];
            int spaces = start + hist[32];
            check(countTwo(a, from, to, start, start), ((long)lines << 32) | (spaces & 0xffff_ffffL));
            check(countWithStore(a, from, to, output), hist[10] + hist[32]);
            int seen = 0;
            for (int i = from; i < to; i++) {
                check(output[i], a[i] == 10 || a[i] == 32 ? ++seen : 0);
            }
        }
        check(countSet(null, 0, 0), 0);
        try {
            countSet(a, 0, a.length + 1);
            throw new AssertionError("Missing bounds check");
        } catch (ArrayIndexOutOfBoundsException expected) {
        }
    }
}
