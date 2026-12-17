package com.dbpilot.dbpilot_manager.controller;


import com.dbpilot.dbpilot_manager.service.DatabaseConnectionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class NodeHealthController {
    private final DatabaseConnectionService connectionService;

    @Value("${dbpilot.nodes.primary.url}")
    private String primaryUrl;

    @Value("${dbpilot.nodes.replica1.url}")
    private String replica1Url;

    @Value("${dbpilot.nodes.replica2.url}")
    private String replica2Url;

    public NodeHealthController(DatabaseConnectionService connectionService) {
        this.connectionService = connectionService;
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
}