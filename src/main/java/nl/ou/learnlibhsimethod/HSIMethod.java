/*
 * Copyright 2026 Joshua Moerman, Open Universiteit
 * SPDX-License-Identifier: EUPL-1.2
 *
 * # Background information for the HSI method and related algorithms.
 *
 * The HSI-method is part of the family of W-like test generation methods.
 * The original W-method [1] combines a set of prefixes (the state cover)
 * with a set of suffixes (the state characteriser). The Wp-method [2]
 * improves on that by making the state characteriser depend on the current
 * state. This makes it smaller, but this is only correct when testing the
 * transition cover. Hence the Wp-method has two phases. The HSI-method [3]
 * improves on that further, by realising that when the state identifiers
 * are *harmonised*, one does not need the two phases. So it is as simple
 * as the W-method, but with a smaller set of suffixes. The algorithms in [3]
 * are not time-efficient (but more general). We realised that there are
 * efficient algorithms [4] based on the splitting tree algorithm [5], which
 * itself is based on partition refinement [6]. More on this type of test
 * methods can be found in chapter 2 of my thesis [7].
 *
 * - Joshua Moerman
 *
 * # References
 *
 * [1] "Testing Software Design Modeled by Finite-State Machines", 1978
 * T.S. Chow
 * https://doi.org/10.1109/TSE.1978.231496
 *
 * [2] "Test selection based on finite state models", 1991,
 * S. Fujiwara, G. v. Bochmann, F. Khendek, M. Amalou and A. Ghedamsi
 * https://doi.org/10.1109/32.87284
 *
 * [3] "Selecting Test Sequences For Partially-Specified Nondeterministic Finite State Machines", 1994,
 * Gang Luo, Alexandre Petrenko and Gregor V. Bochmann.
 * https://doi.org/10.1007/978-0-387-34883-4_6
 *
 * [4] "Minimal Separating Sequences for All Pairs of States", 2016,
 * Rick Smetsers, Joshua Moerman and David N. Jansen.
 * https://doi.org/10.1007/978-3-319-30000-9_14
 *
 * [5] "Testing finite-state machines: state identification and verification", 1994
 * David Lee and Mihalis Yannakakis
 * https://doi.org/10.1109/12.272431
 *
 * [6] "An n log n algorithm for minimizing states in a finite automaton", 1971,
 * John Hopcroft.
 * https://doi.org/10.1016/B978-0-12-417750-5.50022-1
 *
 * [7] "Nominal Techniques and Black Box Testing for Automata Learning", 2019
 * Joshua Moerman
 * https://joshuamoerman.nl/thesis/
 */
package nl.ou.learnlibhsimethod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Queue;
import java.util.function.Function;
import java.util.stream.Stream;

import de.learnlib.oracle.equivalence.AbstractTestWordEQOracle;
import de.learnlib.oracle.MembershipOracle;
import net.automatalib.automaton.concept.Output;
import net.automatalib.util.automaton.cover.Covers;
import net.automatalib.automaton.UniversalDeterministicAutomaton.RegularAutomaton;
import net.automatalib.word.Word;

@SuppressWarnings("PMD")
public class HSIMethod<A extends RegularAutomaton<?, I, ?, ?, O> & Output<I, D>, I, O, D>
        extends AbstractTestWordEQOracle<A, I, D> {

    // Number of extra state to test for.
    // May be -1 to skip the transition cover.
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
        return generateTestWordsInner(hypothesis, inputs);
    }

    public <S> Stream<Word<I>> generateTestWordsInner(A hypothesis, Collection<? extends I> inputs) {
        // Not sure how to properly align the types here. At runtime this seems fine.
        final var pre = IndexedStateCover.computeStateCover((RegularAutomaton<S, I, ?, ?, ?>) hypothesis, inputs,
                lookahead);
        final var hsi = SplittingTree.computeHarmonisedStateIdentifiers((RegularAutomaton<S, I, ?, ?, O>) hypothesis,
                inputs);

        return pre.entrySet().stream().flatMap(sp -> {
            final var state = sp.getKey();
            final var prefixes = sp.getValue();
            return prefixes.stream().flatMap(p -> {
                return hsi.get(state).stream().map(s -> Word.fromWords(p, s));
            });
        });
    }

    // ***********************
    // ***** STATE COVER *****
    // ***********************
    private final static class IndexedStateCover<S, I> {
        // Since we need to know which state the prefix belong to, we
        // might as well store that information and use it. This makes the
        // computation of the state cover less incremental, but for now it's
        // fast enough.
        public static <S, I> Map<S, Collection<Word<I>>> computeStateCover(RegularAutomaton<S, I, ?, ?, ?> automaton,
                Collection<? extends I> alphabet, int extraStates) {
            // Use AutomatonLib state cover
            final ArrayList<Word<I>> accessSequences = new ArrayList<>();
            Covers.stateCover(automaton, alphabet, accessSequences);

            // We use a queue to immediately add the deeper prefixes
            final Queue<StateSequencePair<S, I>> queue = new ArrayDeque<>();
            for (final var prefix : accessSequences) {
                final var target = automaton.getState(prefix);
                assert target != null;
                queue.add(new StateSequencePair<>(target, prefix, 0));
            }

            // Index into a map
            final Map<S, Collection<Word<I>>> retMap = new HashMap<>();
            while (!queue.isEmpty()) {
                final var sp = queue.poll();

                final var changed = retMap.computeIfAbsent(sp.state, k -> new HashSet<>()).add(sp.prefix);

                // Note the <=. We want to extend at least once to obtain a
                // transition cover. (Unless extraState == -1.)
                if (changed && sp.depth <= extraStates) {
                    for (final var symbol : alphabet) {
                        final var target = automaton.getSuccessor(sp.state, symbol);
                        queue.add(new StateSequencePair<S, I>(target,
                                Word.fromWords(sp.prefix, Word.fromSymbols(symbol)), sp.depth + 1));
                    }
                }
            }

            return retMap;
        }

        private static record StateSequencePair<S, I>(S state, Word<I> prefix, int depth) {
        }
    }

    // ***********************
    // * STATE CHARACTERISER *
    // ***********************
    private final static class SplittingTree<S, I, O> {
        public static <S, I, O> Map<S, Collection<Word<I>>> computeHarmonisedStateIdentifiers(
                RegularAutomaton<S, I, ?, ?, O> automaton, Collection<? extends I> alphabet) {
            final SplittingTree<S, I, O> tree = new SplittingTree<>(automaton, alphabet);
            tree.refine(automaton, alphabet);
            return tree.getHarmonisedStateIdentifiers();
        }

        private static record InnerNode(int id) {
            public InnerNode next() {
                return new InnerNode(this.id + 1);
            }
        }

        private static record Block(int id) {
            public Block next() {
                return new Block(this.id + 1);
            }
        }

        private static record InnerNodeOutput<O>(InnerNode node, O output) {
        }

        private static record Splitter<S, I, O>(Map<O, List<S>> split, O leftOut, Word<I> witness) {
        }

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

        private SplittingTree(RegularAutomaton<S, I, ?, ?, O> automaton, Collection<? extends I> alphabet) {
            final var states = automaton.getStates();

            // Initialize partition
            this.partition = new HashMap<>();
            currentBlockId = new Block(0);
            for (final var state : states) {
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
        private Map<S, Collection<Word<I>>> getHarmonisedStateIdentifiers() {
            final HashMap<S, Collection<Word<I>>> returnMap = new HashMap<>();
            for (final var bla : partition.entrySet()) {
                Collection<Word<I>> stateIdentifier = new ArrayList<>();
                getLabelsRecursively(blockParent.get(bla.getValue()).node, stateIdentifier);
                returnMap.put(bla.getKey(), stateIdentifier);
            }
            return returnMap;
        }

        private void getLabelsRecursively(InnerNode n, Collection<Word<I>> acc) {
            final var newSuffix = labels.get(n);
            boolean isPrefix = false;
            for (final var suffix : acc) {
                if (newSuffix.isPrefixOf(suffix)) {
                    isPrefix = true;
                    break;
                }
            }
            // This omission is only possible for Mealy-type behaviour.
            if (!isPrefix) {
                acc.add(labels.get(n));
            }
            final var parent = innerParent.get(n);
            if (parent != null) {
                getLabelsRecursively(parent.node, acc);
            }
        }

        // Partition refinement. (Currently specific to Mealy type machines.)
        private void refine(RegularAutomaton<S, I, ?, ?, O> automaton, Collection<? extends I> alphabet) {
            // Some pre-computation
            // compute predecessors (does this already exist in AutomatonLib?)
            final Map<I, Map<S, List<S>>> preds = new HashMap<>();
            for (final var symbol : alphabet) {
                final HashMap<S, List<S>> revMap = new HashMap<>();
                for (final var s : automaton.getStates()) {
                    // should be using the deterministic structure maybe?
                    for (final var t : automaton.getSuccessors(s, symbol)) {
                        revMap.computeIfAbsent(t, k -> new ArrayList<>()).add(s);
                    }
                }
                preds.put(symbol, revMap);
            }

            // partition refinement, start with empty queue of splitters
            final Queue<Splitter<S, I, O>> queue = new ArrayDeque<>();

            // First we split on direct output (in this case Mealy)
            for (final var symbol : alphabet) {
                final var subQueue = refineWithOutput(Word.fromSymbols(symbol),
                        s -> automaton.getTransitionProperty(s, symbol));
                queue.addAll(subQueue);
            }

            // Then we split using the transition structure
            while (!queue.isEmpty()) {
                final var splitter = queue.poll();
                for (final var symbol : alphabet) {
                    final var subQueue = refineWithSplitter(symbol, s -> preds.get(symbol).getOrDefault(s, List.of()),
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
                final var o = out.apply(s);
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
                var bb = extractBiggest(children);
                var biggestSize = bb.getValue().size();
                var biggestOutput = bb.getKey();

                // update states, on the smaller blocks
                for (final var os : children.entrySet()) {
                    final var o = os.getKey();
                    final var ss = os.getValue();

                    for (final var s : ss) {
                        partition.put(s, currentBlockId);
                    }

                    blockParent.put(currentBlockId, new InnerNodeOutput<>(currentNodeId, o));
                    size.put(currentBlockId, ss.size());

                    currentBlockId = currentBlockId.next();
                }

                // Only if it is not the first split, we have to update
                if (blockParent.containsKey(b)) {
                    final var currentParent = blockParent.get(b);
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
        private Collection<Splitter<S, I, O>> refineWithSplitter(I symbol, Function<S, Collection<S>> predecessors,
                Splitter<S, I, O> splitter) {
            final Map<Block, Map<O, List<S>>> childsMap = new HashMap<>();

            // for each block in the splitter, follow the predecessors,
            // and split them. Remember that one block is left out from splitter.
            splitter.split.forEach((o, ss) -> {
                for (final var state : ss) {
                    for (final var pred : predecessors.apply(state)) {
                        final var block = partition.get(pred);
                        childsMap.computeIfAbsent(block, k -> new HashMap<>())
                                .computeIfAbsent(o, k -> new ArrayList<>()).add(pred);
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

                // Check whether the block actually split or not, by comparing
                // with the old size. If not split: remove.
                if (children.getValue().values().iterator().next().size() == size.get(children.getKey())) {
                    return true;
                }

                // else: keep
                return false;
            });

            final ArrayList<Splitter<S, I, O>> queueToReturn = new ArrayList<>();

            // update blocks
            childsMap.forEach((b, children) -> {
                var sizeMoved = 0;
                // update subblock
                for (final var kv : children.entrySet()) {
                    final var states = kv.getValue();
                    for (final var s : states) {
                        partition.put(s, currentBlockId);
                    }
                    blockParent.put(currentBlockId, new InnerNodeOutput<>(currentNodeId, kv.getKey()));
                    sizeMoved += states.size();
                    size.put(currentBlockId, states.size());

                    currentBlockId = currentBlockId.next();
                }

                // handle left over subblock
                // Should b be remove if missingSize = 0?
                final var oldSize = size.get(b);
                final var missingSize = oldSize - sizeMoved;
                size.put(b, missingSize);

                // b should become a child of the current (new) node
                // and make the current node a childe of b's old parent
                final var parentWithO = blockParent.get(b);
                final var witness = Word.fromWords(Word.fromLetter(symbol), splitter.witness); // NOT EFFICIENT
                innerParent.put(currentNodeId, parentWithO);
                blockParent.put(b, new InnerNodeOutput<>(currentNodeId, splitter.leftOut));
                labels.put(currentNodeId, witness);

                // Then make a new splitter
                if (missingSize == 0) {
                    // need to pick the new subblock to skip
                    var bb = extractBiggest(children);
                    queueToReturn.add(new Splitter<>(children, bb.getKey(), witness));
                } else {
                    queueToReturn.add(new Splitter<>(children, splitter.leftOut, witness));
                }

                currentNodeId = currentNodeId.next();
            });

            return queueToReturn;
        }

        // Extrats the biggest element in a Map, and return it. Also
        // removes this element. (This updates the parameter!)
        private Entry<O, List<S>> extractBiggest(Map<O, List<S>> map) {
            int biggest = 0;
            Entry<O, List<S>> biggestEntry = null;
            for (final var bb : map.entrySet()) {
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
}
