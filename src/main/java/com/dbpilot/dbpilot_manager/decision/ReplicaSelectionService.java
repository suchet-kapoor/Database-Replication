package com.dbpilot.dbpilot_manager.decision;

import com.dbpilot.dbpilot_manager.model.ReplicaCandidate;
import com.dbpilot.dbpilot_manager.service.DatabaseConnectionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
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

    public List<ReplicaCandidate> getEligibleCandidates(
            List<ReplicaCandidate> candidates) {

        return candidates.stream()
                .filter(this::isBasicCandidate)
                .collect(Collectors.toList());
    }

    public List<ReplicaCandidate> collectCandidates() {

        List<ReplicaCandidate> candidates = new ArrayList<>();

        ReplicaCandidate replica1 =
                connectionService.getReplicaCandidate(
                        "replica1", replica1Url);

        ReplicaCandidate replica2 =
                connectionService.getReplicaCandidate(
                        "replica2", replica2Url);

        candidates.add(replica1);
        candidates.add(replica2);

        return candidates;
    }

    public List<ReplicaCandidate> selectEligibleCandidates() {

        List<ReplicaCandidate> candidates = collectCandidates();

        return getEligibleCandidates(candidates);
    }

    public boolean hasCompleteGtidHistory(ReplicaCandidate candidate, ReplicaCandidate otherCandidate) {

        return connectionService.isGtidSubset(
                replica1Url,
                otherCandidate.getExecutedGtidSet(),
                candidate.getExecutedGtidSet()
        );
    }
    private boolean hasValidGtid(ReplicaCandidate candidate) {
        String gtid = candidate.getExecutedGtidSet();
        return gtid != null && !gtid.isBlank();
    }
    public boolean isBasicCandidate(ReplicaCandidate candidate) {
        return candidate.isConnected()
                && candidate.isSqlRunning()
                && hasValidGtid(candidate);
    }

    public boolean hasMoreTransactions(ReplicaCandidate candidate, ReplicaCandidate otherCandidate) {
        boolean candidateContainsOther = hasCompleteGtidHistory(candidate, otherCandidate);
        boolean otherContainsCandidate = hasCompleteGtidHistory(otherCandidate, candidate);
        return candidateContainsOther && !otherContainsCandidate;
    }

    public ReplicaCandidate findMostCompleteCandidate(List<ReplicaCandidate> candidates) {
        for (ReplicaCandidate candidate : candidates) { boolean containsAllOthers = true;
            for (ReplicaCandidate other : candidates) {
                if (candidate == other) {continue;
                }
                if (!hasCompleteGtidHistory(candidate, other)) { containsAllOthers = false;
                    break;
                }
            }
            if (containsAllOthers) {return candidate;
            }
        }
        return null;
    }
}