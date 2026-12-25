package com.dbpilot.dbpilot_manager.controller;


import com.dbpilot.dbpilot_manager.model.NodeHealthStatus;
import com.dbpilot.dbpilot_manager.model.ReplicaCandidate;
import com.dbpilot.dbpilot_manager.service.DatabaseConnectionService;
import com.dbpilot.dbpilot_manager.service.NodeMonitoringService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import com.dbpilot.dbpilot_manager.decision.ReplicaSelectionService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
public class NodeHealthController {
    private final DatabaseConnectionService connectionService;
    private final  NodeMonitoringService monitoringService;

    @Value("${dbpilot.nodes.primary.url}")
    private String primaryUrl;

    @Value("${dbpilot.nodes.replica1.url}")
    private String replica1Url;

    @Value("${dbpilot.nodes.replica2.url}")
    private String replica2Url;

    private final ReplicaSelectionService replicaSelectionService;

    public NodeHealthController(DatabaseConnectionService connectionService, NodeMonitoringService monitoringService , ReplicaSelectionService replicaSelectionService) {
        this.connectionService = connectionService;
        this.monitoringService = monitoringService;
        this.replicaSelectionService = replicaSelectionService;
    }

    @GetMapping("/monitoring")
    public Map<String, NodeHealthStatus> getMonitoringStatus() {
        return monitoringService.getNodeStatuses();
    }

    @GetMapping("/monitoring/summary")
    public Map<String, Object> getMonitoringSummary() {

        Map<String, Object> summary = new HashMap<>();

        summary.put("healthyNodes",
                monitoringService.getHealthyNodeCount());

        summary.put("totalNodes", 3);

        return summary;
    }

    @GetMapping("/api/health")
    public Map<String, Boolean> checkNodes() {
        return Map.of(
                "primary", connectionService.checkConnection(primaryUrl),
                "replica1", connectionService.checkConnection(replica1Url),
                "replica2", connectionService.checkConnection(replica2Url)
        );
    }

    @GetMapping("/api/nodes")
    public Map<String,Object> getNodes() {
        return Map.of(
                "primary" , connectionService.getNodeInfo(primaryUrl),
                "replica1" , connectionService.getNodeInfo(replica1Url),
                "replica2", connectionService.getNodeInfo(replica2Url)
        );
    }

    @GetMapping("api/status")
    public Map<String,Object> getStatus() {
        return Map.of(
                "primary" , connectionService.getReplicationStatus(primaryUrl),
                "replica1" , connectionService.getReplicationStatus(replica1Url),
                "replica2", connectionService.getReplicationStatus(replica2Url)
        );
    }

    @GetMapping("/api/primary")
    public Map<String, Object> detectPrimary() {

        Map<String, Object> nodes = Map.of(
                "mysql-primary", connectionService.isWritable(primaryUrl),
                "mysql-replica1", connectionService.isWritable(replica1Url),
                "mysql-replica2", connectionService.isWritable(replica2Url)
        );

        List<String> writableNodes = nodes.entrySet()
                .stream()
                .filter(entry -> Boolean.TRUE.equals(entry.getValue()))
                .map(Map.Entry::getKey)
                .toList();

        return Map.of(
                "writableNodes", writableNodes,
                "primaryCount", writableNodes.size(),
                "status", writableNodes.size() == 1
                        ? "SINGLE_PRIMARY"
                        : "CHECK_REQUIRED"
        );
    }
    @GetMapping("/api/gtid")
    public Map<String, Object> getGtidStatus() {

        return Map.of(
                "primary", connectionService.getGtidInfo(primaryUrl),
                "replica1", connectionService.getGtidInfo(replica1Url),
                "replica2", connectionService.getGtidInfo(replica2Url)
        );
    }

    @GetMapping("/api/replicas")
    public List<ReplicaCandidate> getReplicaCandidates() {
        return replicaSelectionService.selectEligibleCandidates();
    }

}
