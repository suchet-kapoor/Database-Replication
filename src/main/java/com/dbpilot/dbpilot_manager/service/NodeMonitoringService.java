package com.dbpilot.dbpilot_manager.service;

import com.dbpilot.dbpilot_manager.model.NodeHealthStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class NodeMonitoringService {

    private final DatabaseConnectionService databaseConnectionService;
    public NodeMonitoringService(DatabaseConnectionService databaseConnectionService){
        this.databaseConnectionService = databaseConnectionService;
    }


    private static final Logger log =
            LoggerFactory.getLogger(NodeMonitoringService.class);

    @Value("${dbpilot.nodes.primary.url}")
    private String primaryUrl;

    @Value("${dbpilot.nodes.replica1.url}")
    private String replica1Url;

    @Value("${dbpilot.nodes.replica2.url}")
    private String replica2Url;

    @Scheduled(fixedDelay = 5000)
    public void moniterNodes(){
        boolean primary = databaseConnectionService.checkConnection(primaryUrl);
        boolean replica1 = databaseConnectionService.checkConnection(replica1Url);
        boolean replica2 = databaseConnectionService.checkConnection(replica2Url);

        nodeStatuses.put("primary",
                new NodeHealthStatus("primary", primary));

        nodeStatuses.put("replica1",
                new NodeHealthStatus("replica1", replica1));

        nodeStatuses.put("replica2",
                new NodeHealthStatus("replica2", replica2));

        log.info("DBPilot node health updated.");

    }
    public Map<String, NodeHealthStatus> getNodeStatuses() {
        return nodeStatuses;
    }

    private final Map<String, NodeHealthStatus> nodeStatuses =
            new ConcurrentHashMap<>();
            boolean primary = databaseConnectionService.checkConnection(primaryUrl);
            boolean replica1 = databaseConnectionService.checkConnection(replica1Url);
            boolean replica2 = databaseConnectionService.checkConnection(replica2Url);
            log.info(
                    "DBPilot Health | Primary: {}, Replica1: {}, Replica2: {}",
                    primary, replica1, replica2
            );
    }
}
