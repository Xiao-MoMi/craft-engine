package net.momirealms.craftengine.core.pack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Consumer;

final class PackDependencies {

    private PackDependencies() {
    }

    static Map<String, Pack> resolve(Map<String, Pack> packs, Consumer<String> warn) {
        if (packs.values().stream().allMatch(pack -> pack.dependencies().isEmpty())) {
            return packs;
        }
        Map<String, Node> nodes = new LinkedHashMap<>();
        for (Pack pack : packs.values()) {
            nodes.put(pack.id(), new Node(pack, nodes.size()));
        }

        // Among packs whose dependencies are ready, preserve the original discovery priority.
        PriorityQueue<Node> ready = new PriorityQueue<>(Comparator.comparingInt(node -> node.order));
        for (Node node : nodes.values()) {
            if (node.pack.configuredEnabled()) {
                for (String id : node.pack.dependencies()) {
                    Node dependency = nodes.get(id);
                    if (dependency == null) {
                        node.block("missing dependency '" + id + "'", warn);
                        break;
                    }
                    dependency.dependents.add(node);
                    node.remaining++;
                }
            }
            if (node.remaining == 0 || !node.pack.enabled()) {
                ready.add(node);
            }
        }

        Map<String, Pack> ordered = new LinkedHashMap<>();
        while (!ready.isEmpty()) {
            Node node = ready.remove();
            node.remaining = 0;
            ordered.put(node.pack.id(), node.pack);
            for (Node dependent : node.dependents) {
                if (!dependent.pack.enabled()) {
                    continue;
                }
                if (!node.pack.enabled()) {
                    String reason = node.pack.configuredEnabled() ? "blocked dependency" : "disabled dependency";
                    dependent.block(reason + " '" + node.pack.id() + "'", warn);
                    ready.add(dependent);
                } else if (--dependent.remaining == 0) {
                    ready.add(dependent);
                }
            }
        }

        // The remaining packs are in a cycle or depend on one. Report the unresolved edge in each case.
        for (Node node : nodes.values()) {
            if (node.remaining == 0) {
                continue;
            }
            for (String id : node.pack.dependencies()) {
                if (nodes.get(id).remaining > 0) {
                    node.block("dependency cycle via '" + id + "'", warn);
                    ordered.put(node.pack.id(), node.pack);
                    break;
                }
            }
        }
        return ordered;
    }

    private static final class Node {
        private final List<Node> dependents = new ArrayList<>();
        private final int order;
        private Pack pack;
        private int remaining;

        private Node(Pack pack, int order) {
            this.pack = pack;
            this.order = order;
        }

        private void block(String reason, Consumer<String> warn) {
            this.pack = this.pack.blocked(reason);
            warn.accept("Skipping pack '" + this.pack.id() + "': " + reason);
        }
    }
}
