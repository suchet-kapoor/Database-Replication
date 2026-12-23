package com.dbpilot.dbpilot_manager.model;
import java.time.LocalDateTime;

public class NodeHealthStatus {

    private String nodeName;
    private boolean connected;
    private LocalDateTime lastChecked;

    public NodeHealthStatus(String nodeName, boolean connected) {
        this.nodeName = nodeName;
        this.connected = connected;
        this.lastChecked = LocalDateTime.now();
    }

    public String getNodeName() {
        return nodeName;
    }

    public boolean isConnected() {
        return connected;
    }

    public LocalDateTime getLastChecked() {
        return lastChecked;
    }

}
