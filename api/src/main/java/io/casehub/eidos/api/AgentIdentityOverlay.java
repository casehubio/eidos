package io.casehub.eidos.api;

/**
 * Composes an overlay on top of an authored agent descriptor.
 *
 * <p>Pipeline semantics: when multiple overlays are registered, each
 * receives the output of the previous overlay. Lower {@link #priority()}
 * values run first.
 *
 * <p>Contract: return the input descriptor unchanged (same object
 * reference) if no modification is needed.
 */
public interface AgentIdentityOverlay {

    AgentDescriptor apply(AgentDescriptor authored);

    default int priority() { return 0; }
}
