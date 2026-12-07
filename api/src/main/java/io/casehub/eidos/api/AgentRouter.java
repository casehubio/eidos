package io.casehub.eidos.api;

import java.util.List;

public interface AgentRouter {
    AgentRoutingResult route(AgentRoutingRequest request);
    List<AgentRoutingCandidate> routeAll(AgentRoutingRequest request);
}
