package com.dbpilot.dbpilot_manager.decision;

import com.dbpilot.dbpilot_manager.model.ReplicaCandidate;
import com.dbpilot.dbpilot_manager.service.DatabaseConnectionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class ReplicaSelectionService {

    private final DatabaseConnectionService connectionService;

    @Value("${dbpilot.nodes.replica1.url}")
    private String replica1Url;

    @Value("${dbpilot.nodes.replica2.url}")
    private String replica2Url;

    public ReplicaSelectionService(
            DatabaseConnectionService connectionService) {
        this.connectionService = connectionService;
    }

    public boolean isBasicCandidate(ReplicaCandidate candidate) {

        return candidate.isConnected()
                && candidate.isSqlRunning();
    }
    public List<ReplicaCandidate> getEligibleCandidates(
            List<ReplicaCandidate> candidates) {

        return candidates.stream()
                .filter(this::isBasicCandidate)
                .collect(Collectors.toList());
    }



}
