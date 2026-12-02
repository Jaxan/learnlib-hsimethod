/*
 * Copyright 2026 Joshua Moerman, Open Universiteit
 * SPDX-License-Identifier: EUPL-1.2
 */
package nl.ou.learnlibhsimethod;

import java.util.Collection;
import java.util.stream.Stream;

import org.checkerframework.checker.units.qual.A;

import de.learnlib.oracle.equivalence.AbstractTestWordEQOracle;
import de.learnlib.oracle.MembershipOracle;
import net.automatalib.automaton.concept.Output;
import net.automatalib.automaton.UniversalDeterministicAutomaton.RegularAutomaton;
import net.automatalib.word.Word;

public class HSIMethod<A extends RegularAutomaton<?, I, ?, ?, ?> & Output<I, D>, I, D>
        extends AbstractTestWordEQOracle<A, I, D> {

    private final int lookahead;

    public HSIMethod(MembershipOracle<I, D> membershipOracle) {
        this(membershipOracle, 1);
    }

    public HSIMethod(MembershipOracle<I, D> membershipOracle, int lookahead) {
        this(membershipOracle, lookahead, 1);
    }

    public HSIMethod(MembershipOracle<I, D> membershipOracle, int lookahead, int batchSize) {
        super(membershipOracle, batchSize);
        this.lookahead = lookahead;
    }

    @Override
    public Stream<Word<I>> generateTestWords(A hypothesis, Collection<? extends I> inputs) {
        // TODO: implement
        return Stream.of(Word.epsilon());
    }

}
