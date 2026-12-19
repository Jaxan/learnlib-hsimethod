/* Copyright (C) 2013-2026 TU Dortmund University
 * This file is part of AutomataLib <https://automatalib.net>.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package net.automatalib.util.automaton.conformance;

import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

import net.automatalib.alphabet.Alphabet;
import net.automatalib.alphabet.impl.Alphabets;
import net.automatalib.automaton.UniversalDeterministicAutomaton.RegularAutomaton;
import net.automatalib.automaton.concept.DeterministicSuffixOutputAutomaton;
import net.automatalib.automaton.fsa.impl.CompactDFA;
import net.automatalib.automaton.transducer.impl.CompactMealy;
import net.automatalib.automaton.transducer.impl.CompactMoore;
import net.automatalib.common.util.Pair;
import net.automatalib.common.util.mapping.Mapping;
import net.automatalib.util.automaton.random.RandomAutomata;
import net.automatalib.word.Word;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class HSIMethodTestsIteratorTest {

    private static final int SIZE = 10;
    private static final Alphabet<Character> INPUTS = Alphabets.characters('a', 'd');
    private static final Alphabet<Integer> OUTPUTS = Alphabets.integers(0, 3);

    @DataProvider(name = "automata")
    public static Object[] buildAutomata() {
        final CompactDFA<Character> dfa = RandomAutomata.randomDFA(new Random(42), SIZE, INPUTS);
        final CompactMealy<Character, Integer> mealy =
                RandomAutomata.randomMealy(new Random(42), SIZE, INPUTS, OUTPUTS);
        final CompactMoore<Character, Integer> moore =
                RandomAutomata.randomMoore(new Random(42), SIZE, INPUTS, OUTPUTS);

        return new Object[] {dfa, mealy, moore};
    }

    @Test(dataProvider = "automata")
    public <S> void testStateCover(RegularAutomaton<S, Character, ?, ?, ?> automaton) {

        final Mapping<S, Collection<Word<Character>>> cover =
                HSIMethodTestsIterator.computeCover(automaton, INPUTS, -1);

        for (S s : automaton) {
            final Collection<Word<Character>> sequences = cover.get(s);
            Assert.assertNotNull(sequences);
            Assert.assertEquals(sequences.size(), 1);

            final Word<Character> as = sequences.iterator().next();
            Assert.assertEquals(automaton.getState(as), s);
        }
    }

    @Test(dataProvider = "automata")
    public <S> void testTransitionCover(RegularAutomaton<S, Character, ?, ?, ?> automaton) {

        final HashSet<Pair<S, Character>> transitionsToTest = new HashSet<>();
        for (S s : automaton) {
            for (Character i : INPUTS) {
                transitionsToTest.add(Pair.of(s, i));
            }
        }

        final Mapping<S, Collection<Word<Character>>> cover = HSIMethodTestsIterator.computeCover(automaton, INPUTS, 0);

        for (S s : automaton) {
            final Collection<Word<Character>> sequences = cover.get(s);
            Assert.assertNotNull(sequences);
            Assert.assertFalse(sequences.isEmpty());

            for (Word<Character> seq : sequences) {
                if (!seq.isEmpty()) {
                    final S reached = automaton.getState(seq.prefix(-1));
                    final Character input = seq.lastSymbol();
                    transitionsToTest.remove(Pair.of(reached, input));
                }
            }
        }

        Assert.assertTrue(transitionsToTest.isEmpty());
    }

    @Test(dataProvider = "automata")
    public <S, T, D, A extends RegularAutomaton<S, Character, T, ?, ?> & DeterministicSuffixOutputAutomaton<S, Character, T, D>> void testCharacterizationSet(
            A automaton) {

        final Mapping<S, Collection<Word<Character>>> cover =
                HSIMethodTestsIterator.computeHarmonizedStateIdentifiers((RegularAutomaton<S, Character, ?, ?, ?>) automaton,
                                                                         INPUTS);

        for (S s : automaton) {
            final Collection<Word<Character>> sequences = cover.get(s);
            Assert.assertNotNull(sequences);
            Assert.assertFalse(sequences.isEmpty());

            final Set<S> remainingStates = new HashSet<>(automaton.getStates());
            remainingStates.remove(s);

            for (Word<Character> seq : sequences) {
                final D autOut = automaton.computeStateOutput(s, seq);
                final Iterator<S> iter = remainingStates.iterator();

                while (iter.hasNext()) {
                    final D remOut = automaton.computeStateOutput(iter.next(), seq);
                    if (!Objects.equals(autOut, remOut)) {
                        iter.remove();
                    }
                }
            }

            Assert.assertTrue(remainingStates.isEmpty());
        }
    }
}
