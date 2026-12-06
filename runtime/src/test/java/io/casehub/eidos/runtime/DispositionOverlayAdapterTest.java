package io.casehub.eidos.runtime;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentDisposition;
import io.casehub.eidos.api.DispositionValue;
import io.casehub.eidos.api.LivedDispositionSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DispositionOverlayAdapterTest {

    private AgentDescriptor descriptor() {
        return AgentDescriptor.builder()
                .agentId("a1").name("Agent").slot("default").tenancyId("t1")
                .disposition(AgentDisposition.builder()
                        .dispositionProfile(DispositionValue.of("Fi"), DispositionValue.of("Ne"))
                        .build())
                .build();
    }

    @Test
    void noSource_returnsAuthoredUnchanged() {
        var adapter = new DispositionOverlayAdapter((LivedDispositionSource) null);
        var desc = descriptor();

        assertThat(adapter.apply(desc)).isSameAs(desc);
    }

    @Test
    void sourceReturnsSameDisposition_noRebuild() {
        LivedDispositionSource noOp = (agentId, tenancyId, authored) -> authored;
        var adapter = new DispositionOverlayAdapter(noOp);
        var desc = descriptor();

        assertThat(adapter.apply(desc)).isSameAs(desc);
    }

    @Test
    void sourceReturnsDifferentDisposition_rebuilds() {
        var evolved = AgentDisposition.builder()
                .dispositionProfile(
                        new DispositionValue("Fi", 0.6),
                        new DispositionValue("Ne", 0.4))
                .build();
        LivedDispositionSource source = (agentId, tenancyId, authored) -> evolved;
        var adapter = new DispositionOverlayAdapter(source);
        var desc = descriptor();

        var result = adapter.apply(desc);
        assertThat(result).isNotSameAs(desc);
        assertThat(result.disposition()).isSameAs(evolved);
        assertThat(result.agentId()).isEqualTo("a1");
        assertThat(result.name()).isEqualTo("Agent");
    }

    @Test
    void priorityIs1000() {
        var adapter = new DispositionOverlayAdapter((LivedDispositionSource) null);
        assertThat(adapter.priority()).isEqualTo(1000);
    }
}
