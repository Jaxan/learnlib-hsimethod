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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Queue;
import java.util.function.Function;

import net.automatalib.automaton.UniversalDeterministicAutomaton.RegularAutomaton;
import net.automatalib.common.util.collection.AbstractThreeLevelIterator;
import net.automatalib.common.util.mapping.Mapping;
import net.automatalib.common.util.mapping.MutableMapping;
import net.automatalib.util.automaton.cover.Covers;
import net.automatalib.word.Word;

/**
 * The HSI-method is part of the family of W-like test generation methods. The {@link WMethodTestsIterator W-method}
 * combines a set of prefixes (the state cover) with a set of suffixes (the state characterizer). The
 * {@link WpMethodTestsIterator Wp-method} improves on that by making the state characterizer depend on the current
 * state. This makes it smaller, but this is only correct when testing the transition cover. Hence the Wp-method has two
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
 * @param <S>
 *         state type
 * @param <I>
 *         input symbol type
 */
public final class HSIMethodTestsIterator<S, I> extends AbstractThreeLevelIterator<S, Word<I>, Word<I>, Word<I>> {

    private final Mapping<S, Collection<Word<I>>> stateCover;
    private final Mapping<S, Collection<Word<I>>> harmonizedIdentifiers;

    /**
     * Constructor.
     *
     * @param automaton
     *         the automaton for which the testing sequences should be generated
     * @param inputs
     *         the input symbols that should be considered for test sequence generation
     * @param lookahead
     *         number of extra state to test for (may be negative to skip the transition cover)
     */
    public HSIMethodTestsIterator(RegularAutomaton<S, I, ?, ?, ?> automaton,
                                  Collection<? extends I> inputs,
                                  int lookahead) {
        super(automaton.iterator());
        this.stateCover = computeStateCover(automaton, inputs, lookahead);
        this.harmonizedIdentifiers = computeHarmonizedStateIdentifiers(automaton, inputs);
    }

    @Override
    protected Iterator<Word<I>> l2Iterator(S s) {
        return stateCover.get(s).iterator();
    }

    @Override
    protected Iterator<Word<I>> l3Iterator(S s, Word<I> as) {
        return harmonizedIdentifiers.get(s).iterator();
    }

    @Override
    protected Word<I> combine(S s, Word<I> as, Word<I> hsi) {
        return as.concat(hsi);
    }

    // Since we need to know which state the prefix belong to, we
    // might as well store that information and use it. This makes the
    // computation of the state cover less incremental, but for now it's
    // fast enough.
    private static <S, I> Mapping<S, Collection<Word<I>>> computeStateCover(RegularAutomaton<S, I, ?, ?, ?> automaton,
                                                                            Collection<? extends I> alphabet,
                                                                            int extraStates) {
        // Use AutomatonLib state cover
        final ArrayList<Word<I>> accessSequences = new ArrayList<>(automaton.size());
        Covers.stateCover(automaton, alphabet, accessSequences);

        // We use a queue to immediately add the deeper prefixes
        final Queue<StateSequencePair<S, I>> queue = new ArrayDeque<>();
        for (Word<I> prefix : accessSequences) {
            final S target = automaton.getState(prefix);
            assert target != null;
            queue.add(new StateSequencePair<>(target, prefix, 0));
        }

        // Index into a map
        final MutableMapping<S, Collection<Word<I>>> retMap = automaton.createStaticStateMapping();

        while (!queue.isEmpty()) {
            final StateSequencePair<S, I> sp = queue.poll();

            Collection<Word<I>> cover = retMap.get(sp.state);
            if (cover == null) {
                cover = new HashSet<>();
                retMap.put(sp.state, cover);
            }

            final boolean changed = cover.add(sp.prefix);

            // Note the <=. We want to extend at least once to obtain a
            // transition cover. (Unless extraStates == -1.)
            if (changed && sp.depth <= extraStates) {
                for (I symbol : alphabet) {
                    final S target = automaton.getSuccessor(sp.state, symbol);
                    queue.add(new StateSequencePair<>(target, sp.prefix.append(symbol), sp.depth + 1));
                }
            }
        }

        return retMap;
    }

    private static <S, I, O> Mapping<S, Collection<Word<I>>> computeHarmonizedStateIdentifiers(RegularAutomaton<S, I, ?, ?, O> automaton,
                                                                                               Collection<? extends I> alphabet) {
        final SplittingTree<S, I, O> tree = new SplittingTree<>(automaton);
        tree.refine(automaton, alphabet);
        return tree.getHarmonizedStateIdentifiers(automaton);
    }

    // ***********************
    // * STATE CHARACTERIZER *
    // ***********************
    private static final class SplittingTree<S, I, O> {

        // Partition of states to blocks
        private final Map<S, Block> partition;
        private Block currentBlockId;

        // The separating word for this node. We could introduce more sharing
        // here, as concatenation is inefficient with Words.
        private final Map<InnerNode, Word<I>> labels;

        // Tree structure. The unique node without parent is the root.
        private final Map<InnerNode, InnerNodeOutput<O>> innerParent;
        private final Map<Block, InnerNodeOutput<O>> blockParent;
        private InnerNode currentNodeId;

        // Size for each block of the partition.
        private final Map<Block, Integer> size;

        private SplittingTree(RegularAutomaton<S, I, ?, ?, O> automaton) {
            final Collection<S> states = automaton.getStates();

            // Initialize partition
            this.partition = new HashMap<>();
            currentBlockId = new Block(0);
            for (S state : states) {
                partition.put(state, currentBlockId);
            }

            // Initialize splitting tree
            this.labels = new HashMap<>();
            this.innerParent = new HashMap<>();
            this.blockParent = new HashMap<>();
            this.size = new HashMap<>();
            size.put(currentBlockId, states.size());

            currentNodeId = new InnerNode(0);
            currentBlockId = currentBlockId.next();
        }

        // Get HSI strings out of the splitting tree
        private Mapping<S, Collection<Word<I>>> getHarmonizedStateIdentifiers(RegularAutomaton<S, I, ?, ?, O> automaton) {
            final MutableMapping<S, Collection<Word<I>>> returnMap = automaton.createStaticStateMapping();
            for (Entry<S, Block> e : partition.entrySet()) {
                Collection<Word<I>> stateIdentifier = new ArrayList<>();
                getLabelsRecursively(blockParent.get(e.getValue()).node, stateIdentifier);
                returnMap.put(e.getKey(), stateIdentifier);
            }
            return returnMap;
        }

        private void getLabelsRecursively(InnerNode n, Collection<Word<I>> acc) {
            final Word<I> newSuffix = labels.get(n);
            boolean isPrefix = false;
            for (Word<I> suffix : acc) {
                if (newSuffix.isPrefixOf(suffix)) {
                    isPrefix = true;
                    break;
                }
            }
            // This omission is only possible for Mealy-type behavior.
            if (!isPrefix) {
                acc.add(labels.get(n));
            }
            final InnerNodeOutput<O> parent = innerParent.get(n);
            if (parent != null) {
                getLabelsRecursively(parent.node, acc);
            }
        }

        // Partition refinement. (Currently specific to Mealy type machines.)
        private void refine(RegularAutomaton<S, I, ?, ?, O> automaton, Collection<? extends I> alphabet) {
            // Some pre-computation
            // compute predecessors (does this already exist in AutomatonLib?)
            final Map<I, Mapping<S, List<S>>> preds = new HashMap<>();
            for (I symbol : alphabet) {
                final MutableMapping<S, List<S>> revMap = automaton.createStaticStateMapping();
                for (S s : automaton.getStates()) {
                    // should be using the deterministic structure maybe?
                    for (S t : automaton.getSuccessors(s, symbol)) {
                        List<S> list = revMap.get(t);
                        if (list == null) {
                            list = new ArrayList<>();
                            revMap.put(t, list);
                        }
                        list.add(s);
                    }
                }
                preds.put(symbol, revMap);
            }

            // partition refinement, start with empty queue of splitters
            final Queue<Splitter<S, I, O>> queue = new ArrayDeque<>();

            // First we split on direct output (in this case Mealy)
            for (I symbol : alphabet) {
                final Collection<Splitter<S, I, O>> subQueue =
                        refineWithOutput(Word.fromSymbols(symbol), s -> automaton.getTransitionProperty(s, symbol));
                queue.addAll(subQueue);
            }

            // Then we split using the transition structure
            while (!queue.isEmpty()) {
                final Splitter<S, I, O> splitter = queue.poll();
                for (I symbol : alphabet) {
                    final Collection<Splitter<S, I, O>> subQueue = refineWithSplitter(symbol,
                                                                                      s -> Objects.requireNonNullElse(
                                                                                              preds.get(symbol).get(s),
                                                                                              Collections.emptyList()),
                                                                                      splitter);
                    queue.addAll(subQueue);
                }
            }
        }

        // First part of refinement uses the direct outputs. In the case of
        // Mealy this is together with a length-1 word. (For Moore/DFA, the
        // witness can be the empty word.)
        // Returns a queue of splitters which resulted from direct output.
        private Collection<Splitter<S, I, O>> refineWithOutput(Word<I> witness, Function<S, O> out) {
            final Map<Block, Map<O, List<S>>> childsMap = new HashMap<>();

            // for each block, make buckets for each output
            partition.forEach((s, b) -> {
                final O o = out.apply(s);
                // How do people do this in Java? No clue.
                // Might have to think about whether ArrayList is the right data structure here.
                childsMap.computeIfAbsent(b, k -> new HashMap<>()).computeIfAbsent(o, k -> new ArrayList<>()).add(s);
            });

            // remove blocks which did not split
            childsMap.entrySet().removeIf(children -> children.getValue().size() < 2);

            final ArrayList<Splitter<S, I, O>> queueToReturn = new ArrayList<>();

            // update blocks
            childsMap.forEach((b, children) -> {
                // Remove the largest block (updates children)
                Entry<O, List<S>> bb = extractBiggest(children);
                int biggestSize = bb.getValue().size();
                O biggestOutput = bb.getKey();

                // update states, on the smaller blocks
                for (Entry<O, List<S>> os : children.entrySet()) {
                    final O o = os.getKey();
                    final List<S> ss = os.getValue();

                    for (S s : ss) {
                        partition.put(s, currentBlockId);
                    }

                    blockParent.put(currentBlockId, new InnerNodeOutput<>(currentNodeId, o));
                    size.put(currentBlockId, ss.size());

                    currentBlockId = currentBlockId.next();
                }

                // Only if it is not the first split, we have to update
                if (blockParent.containsKey(b)) {
                    final InnerNodeOutput<O> currentParent = blockParent.get(b);
                    innerParent.put(currentNodeId, currentParent);
                }

                // bookkeeping
                labels.put(currentNodeId, witness);
                blockParent.put(b, new InnerNodeOutput<>(currentNodeId, biggestOutput));
                size.put(b, biggestSize);
                currentNodeId = currentNodeId.next();

                queueToReturn.add(new Splitter<>(children, biggestOutput, witness));
            });

            return queueToReturn;
        }

        // After splitting on output, we need to use the transition structure.
        // This function applies a splitter to the whole tree, and this
        // creates more splitters.
        private Collection<Splitter<S, I, O>> refineWithSplitter(I symbol,
                                                                 Function<S, Collection<S>> predecessors,
                                                                 Splitter<S, I, O> splitter) {
            final Map<Block, Map<O, List<S>>> childsMap = new HashMap<>();

            // for each block in the splitter, follow the predecessors,
            // and split them. Remember that one block is left out from splitter.
            splitter.split.forEach((o, ss) -> {
                for (S state : ss) {
                    for (S pred : predecessors.apply(state)) {
                        final Block block = partition.get(pred);
                        childsMap.computeIfAbsent(block, k -> new HashMap<>())
                                 .computeIfAbsent(o, k -> new ArrayList<>())
                                 .add(pred);
                    }
                }
            });

            // Remove non-splits
            childsMap.entrySet().removeIf(children -> {
                // If two or more subblocks -> certain split: keep.
                if (children.getValue().size() >= 2) {
                    return false;
                }

                assert children.getValue().size() == 1;

                // Check whether the block actually split or not, by comparing with the old size.
                // If not split: remove, else: keep
                return children.getValue().values().iterator().next().size() == size.get(children.getKey());
            });

            final ArrayList<Splitter<S, I, O>> queueToReturn = new ArrayList<>();

            // update blocks
            childsMap.forEach((b, children) -> {
                int sizeMoved = 0;
                // update subblock
                for (Entry<O, List<S>> kv : children.entrySet()) {
                    final List<S> states = kv.getValue();
                    for (S s : states) {
                        partition.put(s, currentBlockId);
                    }
                    blockParent.put(currentBlockId, new InnerNodeOutput<>(currentNodeId, kv.getKey()));
                    sizeMoved += states.size();
                    size.put(currentBlockId, states.size());

                    currentBlockId = currentBlockId.next();
                }

                // handle left over subblock
                // Should b be remove if missingSize = 0?
                final int oldSize = size.get(b);
                final int missingSize = oldSize - sizeMoved;
                size.put(b, missingSize);

                // b should become a child of the current (new) node
                // and make the current node a child of b's old parent
                final InnerNodeOutput<O> parentWithO = blockParent.get(b);
                final Word<I> witness = Word.fromWords(Word.fromLetter(symbol), splitter.witness); // NOT EFFICIENT
                innerParent.put(currentNodeId, parentWithO);
                blockParent.put(b, new InnerNodeOutput<>(currentNodeId, splitter.leftOut));
                labels.put(currentNodeId, witness);

                // Then make a new splitter
                if (missingSize == 0) {
                    // need to pick the new subblock to skip
                    Entry<O, List<S>> bb = extractBiggest(children);
                    queueToReturn.add(new Splitter<>(children, bb.getKey(), witness));
                } else {
                    queueToReturn.add(new Splitter<>(children, splitter.leftOut, witness));
                }

                currentNodeId = currentNodeId.next();
            });

            return queueToReturn;
        }

        // Extracts the biggest element in a Map, and return it. Also
        // removes this element. (This updates the parameter!)
        private Entry<O, List<S>> extractBiggest(Map<O, List<S>> map) {
            int biggest = 0;
            Entry<O, List<S>> biggestEntry = null;
            for (Entry<O, List<S>> bb : map.entrySet()) {
                if (bb.getValue().size() > biggest) {
                    biggest = bb.getValue().size();
                    biggestEntry = bb;
                }
            }
            assert biggest > 0;
            assert biggestEntry != null;
            map.remove(biggestEntry.getKey());
            return biggestEntry;
        }
    }

    private record InnerNode(int id) {

        InnerNode next() {
            return new InnerNode(this.id + 1);
        }
    }

    private record Block(int id) {

        Block next() {
            return new Block(this.id + 1);
        }
    }

    private record InnerNodeOutput<O>(InnerNode node, O output) {}

    private record Splitter<S, I, O>(Map<O, List<S>> split, O leftOut, Word<I> witness) {}

    private record StateSequencePair<S, I>(S state, Word<I> prefix, int depth) {}

}
