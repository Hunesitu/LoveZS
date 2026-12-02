package com.lovezs.service.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Straight port of backend_django/lovezs/game_engine.py.
 *
 * <p>A 4-digit number is packed into 4 nibbles (BCD-in-hex), and a 65536-entry lookup
 * table turns "how many positions match" into one XOR + one array read. Hard difficulty
 * therefore stays fast too. Candidate ordering and sample sizes are kept identical so
 * the computer makes the same quality of moves as the Django version.
 */
public final class ComputerBrain {

    public static final String EASY = "easy";
    public static final String NORMAL = "normal";
    public static final String HARD = "hard";
    public static final String DEFAULT_DIFFICULTY = NORMAL;

    private static final int NORMAL_SAMPLE = 400;
    private static final int HARD_EXACT_LIMIT = 1200;
    private static final int HARD_SAMPLE = 900;

    private static final byte[] HITS_TABLE = buildHitsTable();
    private static final int[] ALL_PACKED = new int[10000];
    private static final String[] ALL_STRINGS = new String[10000];

    static {
        for (int n = 0; n < 10000; n++) {
            String text = String.format("%04d", n);
            ALL_STRINGS[n] = text;
            ALL_PACKED[n] = Integer.parseInt(text, 16);
        }
    }

    private final Random rng;
    private final String difficulty;
    private List<Integer> candidates;

    public ComputerBrain(String difficulty) {
        this(difficulty, new Random());
    }

    public ComputerBrain(String difficulty, Random rng) {
        this.difficulty = isValidDifficulty(difficulty) ? difficulty : DEFAULT_DIFFICULTY;
        this.rng = rng;
        this.candidates = allCandidates();
    }

    public static boolean isValidDifficulty(String value) {
        return EASY.equals(value) || NORMAL.equals(value) || HARD.equals(value);
    }

    public static String randomNumber() {
        return String.format("%04d", new Random().nextInt(10000));
    }

    public static boolean isValidNumber(String value) {
        return value != null && value.matches("\\d{4}");
    }

    /** Count of positions where both digit and position match (bulls only). */
    public static int countHits(String secret, String guess) {
        return HITS_TABLE[pack(secret) ^ pack(guess)] & 0xFF;
    }

    public void observe(String guess, int hits) {
        int packedGuess = pack(guess);
        List<Integer> next = new ArrayList<>(candidates.size());
        for (int candidate : candidates) {
            if ((HITS_TABLE[candidate ^ packedGuess] & 0xFF) == hits) {
                next.add(candidate);
            }
        }
        candidates = next.isEmpty() ? allCandidates() : next;
    }

    public String choose() {
        if (candidates.isEmpty()) {
            candidates = allCandidates();
        }
        if (candidates.size() == 1) {
            return unpack(candidates.get(0));
        }
        double waste = switch (difficulty) {
            case EASY -> 0.40;
            case NORMAL -> 0.15;
            default -> 0.0;
        };
        if (rng.nextDouble() < waste) {
            return ALL_STRINGS[rng.nextInt(10000)];
        }
        int chosen;
        if (HARD.equals(difficulty)) {
            if (candidates.size() <= HARD_EXACT_LIMIT) {
                chosen = evaluate(candidates, candidates);
            } else {
                chosen = evaluate(sample(candidates, HARD_SAMPLE), sample(candidates, HARD_SAMPLE));
            }
        } else if (candidates.size() <= NORMAL_SAMPLE) {
            chosen = evaluate(candidates, candidates);
        } else {
            chosen = evaluate(sample(candidates, NORMAL_SAMPLE), sample(candidates, NORMAL_SAMPLE));
        }
        return unpack(chosen);
    }

    public String guessFor(List<GuessRecord> history) {
        for (GuessRecord record : history) {
            observe(record.guess(), record.hits());
        }
        return choose();
    }

    public record GuessRecord(String guess, int hits) {
    }

    private static int evaluate(List<Integer> guesses, List<Integer> pool) {
        int bestGuess = guesses.get(0);
        int bestWorst = Integer.MAX_VALUE;
        int bestNegativeExactHits = Integer.MAX_VALUE;
        for (int guess : guesses) {
            int[] counts = new int[5];
            for (int candidate : pool) {
                counts[HITS_TABLE[guess ^ candidate] & 0xFF]++;
            }
            int worst = Math.max(Math.max(counts[0], counts[1]),
                    Math.max(Math.max(counts[2], counts[3]), counts[4]));
            // Python compares the tuple (max(counts), -counts[4]) lexicographically.
            int negativeExactHits = -counts[4];
            if (bestWorst == Integer.MAX_VALUE || worst < bestWorst
                    || (worst == bestWorst && negativeExactHits < bestNegativeExactHits)) {
                bestGuess = guess;
                bestWorst = worst;
                bestNegativeExactHits = negativeExactHits;
            }
        }
        return bestGuess;
    }

    private List<Integer> sample(List<Integer> source, int count) {
        List<Integer> copy = new ArrayList<>(source);
        Collections.shuffle(copy, rng);
        return new ArrayList<>(copy.subList(0, Math.min(count, copy.size())));
    }

    private static List<Integer> allCandidates() {
        List<Integer> list = new ArrayList<>(10000);
        for (int value : ALL_PACKED) {
            list.add(value);
        }
        return list;
    }

    private static byte[] buildHitsTable() {
        byte[] table = new byte[65536];
        for (int x = 0; x < 65536; x++) {
            int hits = ((x & 0xF) == 0 ? 1 : 0)
                    + ((x & 0xF0) == 0 ? 1 : 0)
                    + ((x & 0xF00) == 0 ? 1 : 0)
                    + ((x & 0xF000) == 0 ? 1 : 0);
            table[x] = (byte) hits;
        }
        return table;
    }

    /** Python's int(number, 16) on a 4-char decimal string. */
    private static int pack(String number) {
        return Integer.parseInt(number, 16);
    }

    /** Python's f'{value:04x}'. */
    private static String unpack(int value) {
        return String.format("%04x", value);
    }
}
