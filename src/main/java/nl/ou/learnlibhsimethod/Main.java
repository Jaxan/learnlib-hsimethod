/*
 * Copyright 2026 Joshua Moerman, Open Universiteit
 * SPDX-License-Identifier: EUPL-1.2
 */
package nl.ou.learnlibhsimethod;

import java.io.IOException;

import de.learnlib.TestWordGenerator;
import de.learnlib.oracle.equivalence.HSIMethodEQOracle;
import de.learnlib.oracle.equivalence.MealyWMethodEQOracle;
import de.learnlib.oracle.equivalence.MealyWpMethodEQOracle;
import de.learnlib.oracle.membership.MealySimulatorOracle;
import net.automatalib.automaton.transducer.MealyMachine;
import net.automatalib.automaton.transducer.impl.CompactMealy;
import net.automatalib.exception.FormatException;

@SuppressWarnings("PMD")
public final class Main {

    /**
     * Runs the main experiment.
     */
    public static void main(String[] args) throws IOException, FormatException {
        System.out.println("\n# Random model");
        run(ExampleModels.randomModel());

        System.out.println("\n# ESM");
        run(ExampleModels.esmModel());

        System.out.println("\n# Hopcrorft B variation");
        run(ExampleModels.hopcroftBVariation());
    }

    /**
     * Runs the experiment on a single model.
     *
     * @param <I>    is the type of input symbols.
     * @param <O>    is the type of output symbols.
     * @param target is the model to generate a test suite for.
     */
    private static <I, O> void run(CompactMealy<I, O> target) {
        System.out.println(". Size: " + target.size());
        System.out.println(". Alphabet: " + target.getInputAlphabet().size());

        // No extra states, because that is a cost which is the same for
        // each method. And this is most efficient. In real applications, one
        // probably uses a positive depth, though.
        final var depth = 0;
        final var sul = new MealySimulatorOracle<>(target);

        run_method(target, new MealyWMethodEQOracle<>(sul, depth));
        run_method(target, new MealyWpMethodEQOracle<>(sul, depth));
        run_method(target, new HSIMethodEQOracle<>(sul, depth));
    }

    /**
     * Runs the experiment for a model and given test generation method.
     *
     * @param <I>    is the type of input symbols.
     * @param <O>    is the type of output symbols.
     * @param target is the model to generate a test suite for.
     * @param oracle is the test generation method.
     */
    private static <I, O> void run_method(CompactMealy<I, O> target,
            TestWordGenerator<MealyMachine<?, I, ?, O>, I> oracle) {
        System.out.println("## " + oracle.getClass());
        final var alphabet = target.getInputAlphabet();

        { // Measuring time to first test.
            final var start = System.currentTimeMillis();
            final var suite = oracle.generateTestWords(target, alphabet);
            final var firstTest = suite.findFirst();
            System.out.println(".   Present: " + firstTest.map(word -> word.length())); // use
            final var end = System.currentTimeMillis();
            System.out.println(".   Time to first test (ms): " + (end - start));
        }
        { // Measuring time to enumerate all tests, and record the size.
            final var start = System.currentTimeMillis();
            final var suite = oracle.generateTestWords(target, alphabet);
            final var count = suite.count();
            System.out.println(".   Count (#): " + count); // use
            final var end = System.currentTimeMillis();
            System.out.println(".   Time to enumerate (ms): " + (end - start));
        }
        { // Removes duplicates, and records the number of distinct tests.
            final var suite = oracle.generateTestWords(target, alphabet);
            final var count = suite.distinct().count();
            System.out.println(".   Distinct count (#): " + count);
        }
    }
}
