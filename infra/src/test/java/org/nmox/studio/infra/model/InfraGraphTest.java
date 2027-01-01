package org.nmox.studio.infra.model;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The canvas graph model: id sequencing that never collides across
 * restores, catalog-checked wiring, and listeners told exactly once
 * per real mutation.
 */
class InfraGraphTest {

    /** Counts what the graph claims happened. */
    private static final class CountingListener implements InfraGraph.Listener {

        final AtomicInteger changes = new AtomicInteger();
        final AtomicInteger statusChanges = new AtomicInteger();

        @Override
        public void graphChanged() {
            changes.incrementAndGet();
        }

        @Override
        public void nodeStatusChanged(InfraGraph.InfraNode node) {
            statusChanges.incrementAndGet();
        }
    }

    @Test
    @DisplayName("Node ids are kind-prefixed and unique")
    void idsAreKindPrefixedAndUnique() {
        InfraGraph graph = new InfraGraph();

        var vpc = graph.addNode(NodeKind.VPC, 0, 0);
        var droplet = graph.addNode(NodeKind.DROPLET, 100, 0);
        var second = graph.addNode(NodeKind.DROPLET, 200, 0);

        assertThat(vpc.id).matches("vpc-[0-9a-f]{6}");
        assertThat(droplet.id).matches("droplet-[0-9a-f]{6}");
        assertThat(second.id).isNotEqualTo(droplet.id);
        assertThat(graph.node(droplet.id)).isSameAs(droplet);
        assertThat(graph.node("droplet-99")).as("stranger id").isNull();
    }

    @Test
    @DisplayName("Two people adding a node to the same design never mint the same id (3.4)")
    void twoPeopleNeverCollide() {
        // Alice and Bob each load the committed design and each add a
        // droplet. With a counter both made droplet-3, and after the
        // keep-both merge Bob's wire resolved to Alice's node.
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (int person = 0; person < 200; person++) {
            InfraGraph clone = new InfraGraph();
            clone.restoreNode("droplet-1", NodeKind.DROPLET, 0, 0);
            clone.restoreNode("droplet-2", NodeKind.DROPLET, 0, 0);
            ids.add(clone.addNode(NodeKind.DROPLET, 0, 0).id);
        }
        // an id is six random digits, so two of 200 are the same about once in 800 runs; three repeats never come by chance
        assertThat(ids).as("200 clones, 200 new ids").hasSizeGreaterThanOrEqualTo(198);
    }

    @Test
    @DisplayName("Restored ids are kept exactly, and a new node never takes one")
    void restoredIdsAreKept() {
        InfraGraph graph = new InfraGraph();

        graph.restoreNode("imported-legacy", NodeKind.VPC, 0, 0);
        graph.restoreNode("droplet-7", NodeKind.DROPLET, 0, 0);
        var next = graph.addNode(NodeKind.DROPLET, 0, 0);

        assertThat(graph.node("imported-legacy")).isNotNull();
        assertThat(graph.node("droplet-7")).isNotNull();
        assertThat(next.id).isNotIn("imported-legacy", "droplet-7");
    }

    @Test
    @DisplayName("Wire validation refuses nulls, self-wires and catalog-forbidden pairs")
    void wireValidation() {
        InfraGraph graph = new InfraGraph();
        var vpc = graph.addNode(NodeKind.VPC, 0, 0);
        var droplet = graph.addNode(NodeKind.DROPLET, 100, 0);
        var domain = graph.addNode(NodeKind.DOMAIN, 200, 0);

        assertThat(graph.canConnect(null, droplet)).isFalse();
        assertThat(graph.canConnect(vpc, null)).isFalse();
        assertThat(graph.canConnect(vpc, vpc)).as("self-wire").isFalse();
        assertThat(graph.canConnect(vpc, domain)).as("catalog forbids vpc->domain").isFalse();
        assertThat(graph.canConnect(vpc, droplet)).isTrue();
        assertThat(graph.canConnect(droplet, vpc)).as("direction matters").isFalse();
    }

    @Test
    @DisplayName("connect refuses duplicates and invalid wires without firing listeners")
    void connectRefusalsAreSilent() {
        InfraGraph graph = new InfraGraph();
        var vpc = graph.addNode(NodeKind.VPC, 0, 0);
        var droplet = graph.addNode(NodeKind.DROPLET, 100, 0);
        CountingListener listener = new CountingListener();
        graph.addListener(listener);

        assertThat(graph.connect(vpc, droplet)).isTrue();
        assertThat(listener.changes).hasValue(1);

        assertThat(graph.connect(vpc, droplet)).as("duplicate").isFalse();
        assertThat(graph.connect(droplet, vpc)).as("invalid direction").isFalse();
        assertThat(listener.changes).as("refusals stay silent").hasValue(1);
        assertThat(graph.getWires()).hasSize(1);
    }

    @Test
    @DisplayName("Removing a node severs its wires; a second removal fires nothing")
    void removalSeversWires() {
        InfraGraph graph = new InfraGraph();
        var vpc = graph.addNode(NodeKind.VPC, 0, 0);
        var droplet = graph.addNode(NodeKind.DROPLET, 100, 0);
        graph.connect(vpc, droplet);
        CountingListener listener = new CountingListener();
        graph.addListener(listener);

        graph.removeNode(droplet);
        assertThat(graph.getNodes()).containsExactly(vpc);
        assertThat(graph.getWires()).isEmpty();
        assertThat(listener.changes).hasValue(1);

        graph.removeNode(droplet);
        assertThat(listener.changes).as("removing a ghost is a no-op").hasValue(1);
    }

    @Test
    @DisplayName("Every real mutation notifies listeners exactly once; removed listeners go silent")
    void listenerAccounting() {
        InfraGraph graph = new InfraGraph();
        CountingListener listener = new CountingListener();
        graph.addListener(listener);

        var vpc = graph.addNode(NodeKind.VPC, 0, 0);        // +1
        var droplet = graph.addNode(NodeKind.DROPLET, 0, 0); // +1
        graph.connect(vpc, droplet);                          // +1
        var wire = graph.getWires().get(0);
        graph.disconnect(wire);                               // +1
        graph.disconnect(wire);                               // +0, already gone
        graph.touch();                                        // +1
        graph.clear();                                        // +1

        assertThat(listener.changes).as("two adds, connect, one real disconnect, touch, clear")
                .hasValue(6);

        graph.removeListener(listener);
        graph.addNode(NodeKind.VPC, 0, 0);
        assertThat(listener.changes).as("removed listener hears nothing").hasValue(6);
    }

    @Test
    @DisplayName("setStatus updates the node and tells status listeners, not graph listeners")
    void statusChangesAreSeparate() {
        InfraGraph graph = new InfraGraph();
        var droplet = graph.addNode(NodeKind.DROPLET, 0, 0);
        CountingListener listener = new CountingListener();
        graph.addListener(listener);

        graph.setStatus(droplet, "deploying");

        assertThat(droplet.status).isEqualTo("deploying");
        assertThat(listener.statusChanges).hasValue(1);
        assertThat(listener.changes).as("status is not a topology change").hasValue(0);
    }

    @Test
    @DisplayName("setStatus with the same value fires nothing — the storm law guard")
    void sameStatusIsSilent() {
        InfraGraph graph = new InfraGraph();
        var droplet = graph.addNode(NodeKind.DROPLET, 0, 0);
        CountingListener listener = new CountingListener();
        graph.addListener(listener);

        graph.setStatus(droplet, "live");
        // cloud sync re-sets "live" on every node on every Refresh pass
        graph.setStatus(droplet, "live");
        graph.setStatus(droplet, "live");

        assertThat(droplet.status).isEqualTo("live");
        assertThat(listener.statusChanges).as("one real change, two echoes").hasValue(1);

        graph.setStatus(droplet, "drifted");
        assertThat(listener.statusChanges).as("a real change still fires").hasValue(2);
    }

    @Test
    @DisplayName("providersOf lists exactly the nodes wired into the target")
    void providersAreTracked() {
        InfraGraph graph = new InfraGraph();
        var vpc = graph.addNode(NodeKind.VPC, 0, 0);
        var droplet = graph.addNode(NodeKind.DROPLET, 100, 0);
        var domain = graph.addNode(NodeKind.DOMAIN, 200, 0);
        graph.connect(vpc, droplet);
        graph.connect(droplet, domain);

        assertThat(graph.providersOf(droplet)).containsExactly(vpc);
        assertThat(graph.providersOf(domain)).containsExactly(droplet);
        assertThat(graph.providersOf(vpc)).as("nothing wires into the vpc").isEmpty();
    }

    @Test
    @DisplayName("clear empties nodes and wires in one announced sweep")
    void clearEmptiesEverything() {
        InfraGraph graph = new InfraGraph();
        var vpc = graph.addNode(NodeKind.VPC, 0, 0);
        graph.connect(vpc, graph.addNode(NodeKind.DROPLET, 100, 0));
        CountingListener listener = new CountingListener();
        graph.addListener(listener);

        graph.clear();

        assertThat(graph.getNodes()).isEmpty();
        assertThat(graph.getWires()).isEmpty();
        assertThat(listener.changes).hasValue(1);
    }

    @Test
    @DisplayName("clearing an already-empty graph fires nothing (no spurious save on fresh launch)")
    void clearWhenEmptyIsSilent() {
        // The regression: on a fresh launch with no .nmoxinfra.json the designer
        // calls load(), which clears the (empty) graph. If clear() fired a change
        // there, the deferred save-debounce would write .nmoxinfra.json into the
        // freshly-created ~/NMOX workspace and churn the canvas repaint listener —
        // an unwanted reaction to a non-change. clear() must be idempotent.
        InfraGraph graph = new InfraGraph();
        CountingListener listener = new CountingListener();
        graph.addListener(listener);

        graph.clear();
        graph.clear();

        assertThat(graph.getNodes()).isEmpty();
        assertThat(listener.changes).as("no change fired for an empty clear").hasValue(0);
    }
}
