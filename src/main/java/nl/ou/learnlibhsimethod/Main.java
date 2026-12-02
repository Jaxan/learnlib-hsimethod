/*
 * Copyright 2026 Joshua Moerman, Open Universiteit
 * SPDX-License-Identifier: EUPL-1.2
 */
package nl.ou.learnlibhsimethod;

import de.learnlib.TestWordGenerator;
import de.learnlib.oracle.equivalence.MealyWMethodEQOracle;
import de.learnlib.oracle.equivalence.MealyWpMethodEQOracle;
import de.learnlib.oracle.membership.MealySimulatorOracle;
import net.automatalib.automaton.transducer.MealyMachine;
import net.automatalib.automaton.transducer.impl.CompactMealy;

/**
 * This example shows the usage of a learning algorithm and an equivalence test
 * as part of an experiment in order to
 * learn a simulated SUL (system under learning).
 */
public final class Main {

    public static void main(String[] args) {
        try {
            System.out.println("\n# Random model");
            run(ExampleModels.randomModel());

            System.out.println("\n# ESM");
            run(ExampleModels.esmModel());

            System.out.println("\n# Hopcrorft B variation");
            run(ExampleModels.hopcroftBVariation());
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static <I, O> void run(CompactMealy<I, O> target) {
        System.out.println(". Size: " + target.size());
        System.out.println(". Alphabet: " + target.getInputAlphabet().size());

        final var depth = 0; // extra states
        final var sul = new MealySimulatorOracle<>(target);

        run_method(target, new MealyWMethodEQOracle<>(sul, depth));
        run_method(target, new MealyWpMethodEQOracle<>(sul, depth));
        run_method(target, new HSIMethod<>(sul, depth));
    }

    private static <I, O> void run_method(CompactMealy<I, O> target,
            TestWordGenerator<MealyMachine<?, I, ?, O>, I> oracle) {
        System.out.println("## " + oracle.getClass());
        final var alphabet = target.getInputAlphabet();
        {
            final var start = System.currentTimeMillis();
            final var suite = oracle.generateTestWords(target, alphabet);
            final var firstTest = suite.findFirst();
            System.out.println(".   Present: " + firstTest.map(word -> word.length())); // use
            final var end = System.currentTimeMillis();
            System.out.println(".   Time to first test (ms): " + (end - start));
        }
        {
            final var start = System.currentTimeMillis();
            final var suite = oracle.generateTestWords(target, alphabet);
            final var count = suite.count();
            System.out.println(".   Count (#): " + count); // use
            final var end = System.currentTimeMillis();
            System.out.println(".   Time to enumerate (ms): " + (end - start));
        }
        {
            final var suite = oracle.generateTestWords(target, alphabet);
            final var count = suite.distinct().count();
            System.out.println(".   Distinct count (#): " + count);
        }
    }
}
