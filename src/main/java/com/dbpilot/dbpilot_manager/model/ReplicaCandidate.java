package com.dbpilot.dbpilot_manager.model;

public class ReplicaCandidate {
        private String nodeName;
        private boolean connected;
        private boolean ioRunning;
        private boolean sqlRunning;
        private String executedGtidSet;

    public ReplicaCandidate(
            String nodeName,
            boolean connected,
            boolean ioRunning,
            boolean sqlRunning,
            String executedGtidSet) {

        this.nodeName = nodeName;
        this.connected = connected;
        this.ioRunning = ioRunning;
        this.sqlRunning = sqlRunning;
        this.executedGtidSet = executedGtidSet;
    }

    public String getNodeName() {
        return nodeName;
    }

    public boolean isConnected() {
        return connected;
    }

    public boolean isIoRunning() {
        return ioRunning;
    }

    public boolean isSqlRunning() {
        return sqlRunning;
    }

    public String getExecutedGtidSet() {
        return executedGtidSet;
    }
}
