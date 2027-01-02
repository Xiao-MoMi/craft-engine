package net.momirealms.craftengine.core.pack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.StringJoiner;
import java.util.function.Consumer;

final class PackDependencies {
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final Consumer<PackDiagnostic> report;
    private final ArrayDeque<Node> search = new ArrayDeque<>();
    private int traversal;

    private PackDependencies(Consumer<PackDiagnostic> report) {
        this.report = report;
    }

    static Map<String, Pack> resolve(Map<String, Pack> packs, PackEnvironment environment, Consumer<PackDiagnostic> report) {
        if (packs.values().stream().noneMatch(pack -> pack.meta().hasRequirements())) {
            return packs;
        }
        PackDependencies graph = new PackDependencies(report);
        for (Pack pack : packs.values()) {
            Node node = new Node(pack, graph.nodes.size());
            graph.nodes.put(pack.id(), node);
            if (pack.enabled()) {
                graph.checkEnvironment(node, environment);
            }
        }
        graph.resolveRequired();
        graph.addOrderingHints();
        return graph.sorted();
    }

    private void checkEnvironment(Node node, PackEnvironment environment) {
        PackRequirements requirements = node.pack.meta().requirements();
        if (!this.matches(node, "Minecraft", requirements.minecraft(), environment.minecraft())) {
            return;
        }
        for (Map.Entry<String, String> plugin : requirements.plugins().entrySet()) {
            String version = environment.pluginVersion().apply(plugin.getKey());
            if (version == null) {
                this.block(node, "resource.pack.missing_plugin", plugin.getKey());
                return;
            }
            if (!this.matches(node, plugin.getKey(), plugin.getValue(), version)) {
                return;
            }
        }
    }

    private boolean matches(Node node, String name, String required, String actual) {
        if (PackRequirements.matches(required, actual)) {
            return true;
        }
        this.block(node, "resource.pack.version", name, required, actual == null ? "?" : actual);
        return false;
    }

    private void resolveRequired() {
        // Walk dependencies iteratively. A back edge identifies the exact cycle, excluding its dependents.
        List<Node> stack = new ArrayList<>();
        for (Node start : this.nodes.values()) {
            if (start.position != Node.NEW || !start.pack.enabled()) {
                continue;
            }
            start.position = 0;
            stack.add(start);
            while (!stack.isEmpty()) {
                Node node = stack.getLast();
                List<String> dependencies = node.pack.dependencies();
                if (!node.pack.enabled() || node.next == dependencies.size()) {
                    node.position = Node.DONE;
                    stack.removeLast();
                    continue;
                }
                String id = dependencies.get(node.next);
                Node parent = this.nodes.get(id);
                if (parent == null) {
                    this.block(node, "resource.pack.missing_dependency", id);
                } else if (!parent.pack.enabled()) {
                    this.block(node, parent.pack.configuredEnabled() ? "resource.pack.blocked_dependency" : "resource.pack.disabled_dependency", id);
                } else if (parent.position == Node.NEW) {
                    parent.position = stack.size();
                    stack.add(parent);
                } else if (parent.position >= 0) {
                    this.blockCycle(stack, parent);
                } else {
                    String required = node.pack.meta().requirements().dependencyVersions().get(id);
                    if (this.matches(node, id, required, parent.pack.meta().version())) {
                        node.next++;
                    }
                }
            }
        }
        for (Node node : this.nodes.values()) {
            if (node.pack.enabled()) {
                for (String id : node.pack.dependencies()) {
                    this.nodes.get(id).before(node);
                }
            }
        }
    }

    private void blockCycle(List<Node> stack, Node parent) {
        List<Node> cycle = stack.subList(parent.position, stack.size());
        StringJoiner chain = new StringJoiner(" → ");
        for (Node member : cycle) {
            chain.add(member.pack.id());
        }
        String path = chain.add(parent.pack.id()).toString();
        for (Node member : cycle) {
            this.block(member, "resource.pack.cycle", path);
        }
    }

    private void block(Node node, String key, String... args) {
        PackDiagnostic issue = PackDiagnostic.error(node.pack.id(), node.pack.source().path(), key, args);
        node.pack = node.pack.blocked(issue);
        this.report.accept(issue);
    }

    private void addOrderingHints() {
        // Required edges always win. Process optional edges in discovery order, dropping only a cyclic hint.
        for (Node node : this.nodes.values()) {
            if (!node.pack.enabled()) {
                continue;
            }
            PackMeta meta = node.pack.meta();
            for (String id : meta.softDependencies()) {
                this.hint(node, this.nodes.get(id), node);
            }
            for (String id : meta.loadAfter()) {
                this.hint(node, this.nodes.get(id), node);
            }
            for (String id : meta.loadBefore()) {
                this.hint(node, node, this.nodes.get(id));
            }
        }
    }

    private void hint(Node owner, Node first, Node second) {
        if (first == null || second == null || !first.pack.enabled() || !second.pack.enabled()) {
            return;
        }
        if (this.reachable(second, first)) {
            this.report.accept(PackDiagnostic.warning(owner.pack.id(), owner.pack.source().path(), "resource.pack.ignored_order", first.pack.id(), second.pack.id()));
        } else {
            first.before(second);
        }
    }

    private boolean reachable(Node start, Node target) {
        if (start == target) {
            return true;
        }
        if (start.dependents.isEmpty() || target.remaining == 0) {
            return false;
        }
        this.traversal++;
        this.search.push(start);
        while (!this.search.isEmpty()) {
            for (Node node : this.search.pop().dependents) {
                if (node == target) {
                    this.search.clear();
                    return true;
                }
                if (node.visited != this.traversal) {
                    node.visited = this.traversal;
                    this.search.push(node);
                }
            }
        }
        return false;
    }

    private Map<String, Pack> sorted() {
        PriorityQueue<Node> ready = new PriorityQueue<>(Comparator.comparingInt(node -> node.order));
        for (Node node : this.nodes.values()) {
            if (node.remaining == 0) {
                ready.add(node);
            }
        }
        Map<String, Pack> ordered = new LinkedHashMap<>();
        while (!ready.isEmpty()) {
            Node node = ready.remove();
            ordered.put(node.pack.id(), node.pack);
            for (Node dependent : node.dependents) {
                if (--dependent.remaining == 0) {
                    ready.add(dependent);
                }
            }
        }
        return ordered;
    }

    private static final class Node {
        private static final int NEW = -1;
        private static final int DONE = -2;
        private final List<Node> dependents = new ArrayList<>();
        private final int order;
        private Pack pack;
        private int position = NEW;
        private int next;
        private int remaining;
        private int visited;

        private Node(Pack pack, int order) {
            this.pack = pack;
            this.order = order;
        }

        private void before(Node other) {
            this.dependents.add(other);
            other.remaining++;
        }
    }
}
