package com.lovezs.service.game;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Port of game_hints.py.
 *
 * <p>The Django code uses random.Random(guess.id).choice(hints) so that polling returns
 * the SAME sentence for a given guess. Python's Mersenne Twister is reproduced here:
 * using java.util.Random would change every hint string for the 513 existing guess rows,
 * which is a visible (if cosmetic) behaviour regression.
 */
public final class GameHints {

    private static final Map<Integer, List<String>> HINTS = Map.of(
            0, List.of("对方一个都没对，你的数字很安全", "对方还在摸黑，稳住优势", "这轮对方完全没中，抓紧机会",
                    "对方离得还远，先手在你这边", "对方还在试探，你可以再快一点", "对方空手而归，别浪费这波优势"),
            1, List.of("对方猜对 1 个，开始有感觉了", "对方摸到一位，要加快节奏", "1 个命中，对方正在找方向",
                    "对方对了 1 个，别被慢慢磨出来", "对方打开了一个缺口，留意", "只对 1 个，形势还稳"),
            2, List.of("对方猜对 2 个，追得有点紧了", "已经对了一半，得抢先一步", "对方中了两处，压力来了",
                    "2 个命中，对方越来越近", "对方找到一半，别让节奏被带走", "对了一半，接下来是决胜阶段"),
            3, List.of("对方只差 1 个就全中，快抢", "3 个命中，胜负就在下一手", "对方已经贴脸了，全力冲刺",
                    "就剩最后一位，别犹豫", "3 个对了，现在拼的是手速", "危险，对方马上要猜穿")
    );

    private GameHints() {
    }

    public static String opponentHint(int hits, long seed) {
        List<String> hints = HINTS.get(hits);
        if (hints == null) {
            return "";
        }
        return hints.get(PythonRandom.choiceIndex(seed, hints.size()));
    }

    /** Minimal MT19937 matching CPython's random.Random(int) for getrandbits/_randbelow. */
    static final class PythonRandom {
        private static final int N = 624;
        private static final int M = 397;
        private final int[] mt = new int[N];
        private int mti = N + 1;

        static int choiceIndex(long seed, int size) {
            if (size <= 1) {
                return 0;
            }
            PythonRandom random = new PythonRandom(keyOf(seed));
            int k = 32 - Integer.numberOfLeadingZeros(size);
            int r = random.genrandInt32() >>> (32 - k);
            while (r >= size) {
                r = random.genrandInt32() >>> (32 - k);
            }
            return r;
        }

        private PythonRandom(int[] key) {
            initGenrand(19650218);
            int i = 1;
            int j = 0;
            for (int k = Math.max(N, key.length); k > 0; k--) {
                mt[i] = (mt[i] ^ ((mt[i - 1] ^ (mt[i - 1] >>> 30)) * 1664525)) + key[j] + j;
                i++;
                j++;
                if (i >= N) {
                    mt[0] = mt[N - 1];
                    i = 1;
                }
                if (j >= key.length) {
                    j = 0;
                }
            }
            for (int k = N - 1; k > 0; k--) {
                mt[i] = (mt[i] ^ ((mt[i - 1] ^ (mt[i - 1] >>> 30)) * 1566083941)) - i;
                i++;
                if (i >= N) {
                    mt[0] = mt[N - 1];
                    i = 1;
                }
            }
            mt[0] = 0x80000000;
        }

        private void initGenrand(int seed) {
            mt[0] = seed;
            for (int i = 1; i < N; i++) {
                mt[i] = 1812433253 * (mt[i - 1] ^ (mt[i - 1] >>> 30)) + i;
            }
            mti = N;
        }

        private int genrandInt32() {
            if (mti >= N) {
                int y;
                for (int kk = 0; kk < N - M; kk++) {
                    y = (mt[kk] & 0x80000000) | (mt[kk + 1] & 0x7FFFFFFF);
                    mt[kk] = mt[kk + M] ^ (y >>> 1) ^ ((y & 1) != 0 ? 0x9908B0DF : 0);
                }
                for (int kk = N - M; kk < N - 1; kk++) {
                    y = (mt[kk] & 0x80000000) | (mt[kk + 1] & 0x7FFFFFFF);
                    mt[kk] = mt[kk + (M - N)] ^ (y >>> 1) ^ ((y & 1) != 0 ? 0x9908B0DF : 0);
                }
                y = (mt[N - 1] & 0x80000000) | (mt[0] & 0x7FFFFFFF);
                mt[N - 1] = mt[M - 1] ^ (y >>> 1) ^ ((y & 1) != 0 ? 0x9908B0DF : 0);
                mti = 0;
            }
            int y = mt[mti++];
            y ^= y >>> 11;
            y ^= (y << 7) & 0x9D2C5680;
            y ^= (y << 15) & 0xEFC60000;
            y ^= y >>> 18;
            return y;
        }

        private static int[] keyOf(long seed) {
            BigInteger value = BigInteger.valueOf(seed).abs();
            List<Integer> key = new ArrayList<>();
            if (value.signum() == 0) {
                key.add(0);
            } else {
                while (value.signum() > 0) {
                    key.add(value.intValue());
                    value = value.shiftRight(32);
                }
            }
            int[] result = new int[key.size()];
            for (int i = 0; i < result.length; i++) {
                result[i] = key.get(i);
            }
            return result;
        }
    }
}
