package com.lovezs.service.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Vectors produced by the original Python implementation (game_engine.py / game_hints.py). */
class CompatibilityTest {

    @Test
    void countHitsMatchesPythonLookupTable() {
        assertEquals(4, ComputerBrain.countHits("1234", "1234"));
        assertEquals(3, ComputerBrain.countHits("1234", "1235"));
        assertEquals(0, ComputerBrain.countHits("1234", "5678"));
        assertEquals(2, ComputerBrain.countHits("0000", "0101"));
        assertEquals(4, ComputerBrain.countHits("0000", "0000"));
    }

    @Test
    void isValidNumberAndRandomNumber() {
        assertTrue(ComputerBrain.isValidNumber("0000"));
        assertTrue(ComputerBrain.isValidNumber("9999"));
        assertFalse(ComputerBrain.isValidNumber("123"));
        assertFalse(ComputerBrain.isValidNumber("12a4"));
        assertTrue(ComputerBrain.isValidNumber(ComputerBrain.randomNumber()));
    }

    @Test
    void computerAlwaysReturnsAValidFourDigitGuess() {
        for (String difficulty : List.of("easy", "normal", "hard")) {
            ComputerBrain brain = new ComputerBrain(difficulty);
            brain.observe("1234", 1);
            brain.observe("5678", 0);
            assertTrue(ComputerBrain.isValidNumber(brain.choose()));
        }
    }

    @Test
    void hintSeedMatchesPythonRandomChoice() {
        // random.Random(seed).choice(list(range(6))) from CPython 3.x
        int[] seeds = {0, 1, 2, 3, 4, 5, 10, 100, 12345, 999999};
        int[] expected = {3, 1, 0, 1, 1, 4, 4, 1, 3, 1};
        for (int i = 0; i < seeds.length; i++) {
            assertEquals(expected[i],
                    GameHints.PythonRandom.choiceIndex(seeds[i], 6),
                    "seed=" + seeds[i]);
        }
    }

    @Test
    void noHintForFourHits() {
        assertEquals("", GameHints.opponentHint(4, 1L));
    }
}
