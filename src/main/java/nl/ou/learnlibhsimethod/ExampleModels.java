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

@SuppressWarnings("PMD")
public final class ExampleModels {

    /**
     * @return a randomly generated Mealy machine with at most 1000 states,
     *         5 inputs and 2 outputs. It is minimal, and the seed is fixed.
     */
    public static CompactMealy<Integer, Character> randomModel() {
        final var random = new Random(42);
        final var size = 2000;
        final var inputs = Alphabets.integers(1, 5);
        final var outputs = Alphabets.characters('a', 'b');
        // By default this method minimised the automaton. We pick only few
        // outputs, so that distinguishing states is hard. Although with 5
        // inputs, many distinguishing sequences (and also access sequences)
        // will be very short. Random automata are generally easy.
        return RandomAutomata.randomMealy(random, size, inputs, outputs);
    }

    /**
     * Model learned from real-world software, from this paper:
     * "Applying Automata Learning in Embedded Control Software", 2015
     * Wouter Smeenk, Joshua Moerman, Frits Vaandrager and David N. Jansen
     * https://doi.org/10.1007/978-3-319-25423-4_5
     *
     * @return The ESM model as Mealy machine: 3410 states and 78 inputs.
     * @throws IOException
     * @throws FormatException
     */
    public static CompactMealy<String, String> esmModel() throws IOException, FormatException {
        try (final var modelFile = ExampleModels.class.getResourceAsStream("/esm.dot")) {
            final var parser = DOTParsers.mealy();
            final var result = parser.readModel(modelFile);
            return result.model;
        }
    }

    /**
     * Example B from the paper (adapted to be a reachable Mealy machine):
     * "An n log n algorithm for minimizing states in a finite automaton", 1971,
     * John Hopcroft.
     * https://doi.org/10.1016/B978-0-12-417750-5.50022-1
     *
     * Same as the example here:
     * https://github.com/steve-anunknown/haal/blob/develop/bench/Bench/Hopcroft.hs
     *
     * @return A Mealy machine based on Hopcrofts B family
     */
    public static CompactMealy<Boolean, Integer> hopcroftBVariation() {
        final var N = 500; // results in 4*N states
        final var inputs = Alphabets.fromArray(false, true);
        final var model = new CompactMealy<Boolean, Integer>(inputs, 4 * N);

        // Surely, there is a better way to do this?
        for (int i = 0; i < 4 * N; i++) {
            model.addState();
        }

        model.setInitial(0, true);

        for (int i = 0; i < 4 * N; i++) {
            // The A transition halves the state space each time, when going
            // backwards. This makes Hopcroft partition refinement very fast.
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

            // The Get transition is changed so that the model is reachable.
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
