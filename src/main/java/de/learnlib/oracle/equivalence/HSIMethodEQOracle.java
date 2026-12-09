/* Copyright (C) 2013-2026 TU Dortmund University
 * This file is part of LearnLib <https://learnlib.de>.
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
package de.learnlib.oracle.equivalence;

import java.util.Collection;
import java.util.stream.Stream;

import de.learnlib.oracle.EquivalenceOracle.DFAEquivalenceOracle;
import de.learnlib.oracle.EquivalenceOracle.MealyEquivalenceOracle;
import de.learnlib.oracle.EquivalenceOracle.MooreEquivalenceOracle;
import de.learnlib.oracle.MembershipOracle;
import de.learnlib.oracle.MembershipOracle.DFAMembershipOracle;
import de.learnlib.oracle.MembershipOracle.MealyMembershipOracle;
import de.learnlib.oracle.MembershipOracle.MooreMembershipOracle;
import de.learnlib.tooling.annotation.refinement.GenerateRefinement;
import de.learnlib.tooling.annotation.refinement.Generic;
import de.learnlib.tooling.annotation.refinement.Interface;
import de.learnlib.tooling.annotation.refinement.Mapping;
import net.automatalib.automaton.UniversalDeterministicAutomaton.RegularAutomaton;
import net.automatalib.automaton.concept.Output;
import net.automatalib.automaton.fsa.DFA;
import net.automatalib.automaton.transducer.MealyMachine;
import net.automatalib.automaton.transducer.MooreMachine;
import net.automatalib.common.util.collection.IteratorUtil;
import net.automatalib.util.automaton.conformance.HSIMethodTestsIterator;
import net.automatalib.word.Word;

/**
 * The HSI-method is part of the family of W-like test generation methods. The {@link WMethodEQOracle W-method} combines
 * a set of prefixes (the state cover) with a set of suffixes (the state characterizer). The
 * {@link WpMethodEQOracle Wp-method} improves on that by making the state characterizer depend on the current state.
 * This makes it smaller, but this is only correct when testing the transition cover. Hence the Wp-method has two
 * phases. The
 * <a href="https://doi.org/10.1007/978-0-387-34883-4_6">HSI-method</a> improves on that further, by realizing that
 * when the state identifiers are <em>harmonized</em>, one does not need the two phases. So it is as simple as the
 * W-method, but with a smaller set of suffixes. The algorithms of <a
 * href="https://doi.org/10.1007/978-0-387-34883-4_6">Luo et al.</a> are not time-efficient but more general. There are
 * <a href="https://doi.org/10.1007/978-3-319-30000-9_14">efficient algorithms</a>  based on the <a
 * href="https://doi.org/10.1109/12.272431">splitting tree algorithm</a> which itself is based on <a
 * href="https://doi.org/10.1016/B978-0-12-417750-5.50022-1">partition refinement</a>. More on this type of test methods
 * can be found in the <a href="https://joshuamoerman.nl/thesis/">thesis</a> of Joshua Moerman.
 *
 * @param <A>
 *         concrete automaton type
 * @param <I>
 *         input symbol type
 * @param <D>
 *         output domain type
 */
@GenerateRefinement(name = "DFAHSIMethodEQOracle",
                    generics = @Generic(value = "I", desc = "input symbol type"),
                    parentGenerics = {@Generic(clazz = DFA.class, generics = {"?", "I"}),
                                      @Generic("I"),
                                      @Generic(clazz = Boolean.class)},
                    typeMappings = @Mapping(from = MembershipOracle.class,
                                            to = DFAMembershipOracle.class,
                                            generics = @Generic("I")),
                    interfaces = @Interface(clazz = DFAEquivalenceOracle.class, generics = @Generic("I")))
@GenerateRefinement(name = "MealyHSIMethodEQOracle",
                    generics = {@Generic(value = "I", desc = "input symbol type"),
                                @Generic(value = "O", desc = "output symbol type")},
                    parentGenerics = {@Generic(clazz = MealyMachine.class, generics = {"?", "I", "?", "O"}),
                                      @Generic("I"),
                                      @Generic(clazz = Word.class, generics = "O")},
                    typeMappings = @Mapping(from = MembershipOracle.class,
                                            to = MealyMembershipOracle.class,
                                            generics = {@Generic("I"), @Generic("O")}),
                    interfaces = @Interface(clazz = MealyEquivalenceOracle.class,
                                            generics = {@Generic("I"), @Generic("O")}))
@GenerateRefinement(name = "MooreHSIMethodEQOracle",
                    generics = {@Generic(value = "I", desc = "input symbol type"),
                                @Generic(value = "O", desc = "output symbol type")},
                    parentGenerics = {@Generic(clazz = MooreMachine.class, generics = {"?", "I", "?", "O"}),
                                      @Generic("I"),
                                      @Generic(clazz = Word.class, generics = "O")},
                    typeMappings = @Mapping(from = MembershipOracle.class,
                                            to = MooreMembershipOracle.class,
                                            generics = {@Generic("I"), @Generic("O")}),
                    interfaces = @Interface(clazz = MooreEquivalenceOracle.class,
                                            generics = {@Generic("I"), @Generic("O")}))
public class HSIMethodEQOracle<A extends RegularAutomaton<?, I, ?, ?, ?> & Output<I, D>, I, D>
        extends AbstractTestWordEQOracle<A, I, D> {

    private final int lookahead;
    private final int expectedSize;

    public HSIMethodEQOracle(MembershipOracle<I, D> membershipOracle) {
        this(membershipOracle, 1);
    }

    public HSIMethodEQOracle(MembershipOracle<I, D> membershipOracle, int lookahead) {
        this(membershipOracle, lookahead, 0);
    }

    public HSIMethodEQOracle(MembershipOracle<I, D> membershipOracle, int lookahead, int expectedSize) {
        this(membershipOracle, lookahead, expectedSize, 1);
    }

    public HSIMethodEQOracle(MembershipOracle<I, D> membershipOracle, int lookahead, int expectedSize, int batchSize) {
        super(membershipOracle, batchSize);
        this.lookahead = lookahead;
        this.expectedSize = expectedSize;
    }

    @Override
    public Stream<Word<I>> generateTestWords(A hypothesis, Collection<? extends I> inputs) {
        return IteratorUtil.stream(new HSIMethodTestsIterator<>((RegularAutomaton<?, I, ?, ?, ?>) hypothesis,
                                                                inputs,
                                                                Math.max(lookahead, expectedSize - hypothesis.size())));
    }

}
