/*
 * Copyright 2026 Joshua Moerman, Open Universiteit
 * SPDX-License-Identifier: EUPL-1.2
 */
package nl.ou.learnlibhsimethod;

import java.io.IOException;
import java.util.Random;

import net.automatalib.alphabet.impl.Alphabets;
import net.automatalib.automaton.transducer.impl.CompactMealy;
import net.automatalib.exception.FormatException;
import net.automatalib.serialization.dot.DOTParsers;
import net.automatalib.util.automaton.random.RandomAutomata;

public final class ExampleModels {

    public static CompactMealy<Integer, Character> randomModel() {
        final var random = new Random(42);
        final var size = 1000;
        final var inputs = Alphabets.integers(1, 5);
        final var outputs = Alphabets.characters('a', 'b');
        return RandomAutomata.randomMealy(random, size, inputs, outputs);
    }

    public static CompactMealy<String, String> esmModel() throws IOException, FormatException {
        final var modelFile = ExampleModels.class.getResourceAsStream("/esm.dot");
        final var parser = DOTParsers.mealy();
        final var result = parser.readModel(modelFile);
        return result.model;
    }

    // from
    // https://github.com/steve-anunknown/haal/blob/develop/bench/Bench/Hopcroft.hs
    public static CompactMealy<Boolean, Integer> hopcroftBVariation() {
        final var N = 200;
        final var inputs = Alphabets.fromArray(false, true);
        final var model = new CompactMealy<Boolean, Integer>(inputs, 4 * N);

        for (int i = 0; i < 4 * N; i++) {
            model.addState();
        }

        model.setInitial(0, true);

        for (int i = 0; i < 4 * N; i++) {
            { // A transition
                var target = 0;
                if (0 <= i && i < N) {
                    target = 2 * N + 2 * i;
                } else if (N <= i && i < 2 * N) {
                    target = 2 * i - 2 * N;
                } else {
                    target = 2 * i - 4 * N;
                }
                assert 0 <= target && target < 4 * N;
                final var output = -1;
                model.addTransition(i, false, target, output);
            }

            { // Get transition
                final var target = i == 0 ? 4 * N - 1 : i - 1;
                assert 0 <= target && target < 4 * N;
                final var output = i < 2 * N ? 1 : 0;
                model.addTransition(i, true, target, output);
            }
        }

        return model;
    }
}
