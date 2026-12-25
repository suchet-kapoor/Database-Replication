package com.dbpilot.dbpilot_manager.service;


import com.dbpilot.dbpilot_manager.model.ReplicaCandidate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.Map;

@Service
public class DatabaseConnectionService {

    @Value("${dbpilot.database.username}")
    private String username;

    @Value("${dbpilot.database.password}")
    private String password;

    public boolean checkConnection(String url) {
        try (Connection connection =
                     DriverManager.getConnection(url, username, password)) {
            return connection.isValid(2);
        } catch (Exception e) {
            return false;
        }
    }

    public Map<String, Object> getNodeInfo(String url) {

        try (Connection connection =
                     DriverManager.getConnection(url, username, password)) {

            Map<String, Object> info = new HashMap<>();

            try (var statement = connection.createStatement();
                 ResultSet result = statement.executeQuery(
                         "SELECT @@hostname AS hostname, " +
                                 "@@server_id AS serverId, " +
                                 "@@read_only AS readOnly, " +
                                 "@@super_read_only AS superReadOnly")) {

                if (result.next()) {
                    info.put("hostname", result.getString("hostname"));
                    info.put("serverId", result.getInt("serverId"));
                    info.put("readOnly", result.getBoolean("readOnly"));
                    info.put("superReadOnly", result.getBoolean("superReadOnly"));
                }
            }
            return info;
        } catch (Exception e) {
            return Map.of("error", e.getMessage());
        }
    }

    public Map<String, Object> getReplicationStatus(String url) {
        try (Connection connection = DriverManager.getConnection(url, username, password);
             var statement = connection.createStatement();
             var result = statement.executeQuery("SHOW REPLICA STATUS")) {

            if (!result.next()) {
                return Map.of("isReplica", false);
            }
            Map<String, Object> status = new HashMap<>();

            status.put("isReplica", true);
            status.put("sourceHost", result.getString("Source_Host"));
            status.put("ioRunning", result.getString("Replica_IO_Running"));
            status.put("sqlRunning", result.getString("Replica_SQL_Running"));
            status.put("secondsBehindSource", result.getObject("Seconds_Behind_Source"));
            return status;
        } catch (Exception e) {
            return Map.of("error", e.getMessage());
        }
    }
    //WE GET TO KNOW WHICH ONE IS PRIMARY dB CURRENTY FROM HERE.
    public boolean isWritable(String url) {
        try (Connection connection = DriverManager.getConnection(url, username, password);
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT @@global.read_only, @@global.super_read_only")) {

            if (result.next()) {
                return !result.getBoolean(1) && !result.getBoolean(2);
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public Map<String, Object> getGtidInfo(String url) {
        try (Connection connection = DriverManager.getConnection(url, username, password);
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT @@GLOBAL.gtid_executed AS executed, " +
                             "@@GLOBAL.gtid_purged AS purged")) {

            if (result.next()) {
                return Map.of(
                        "executedGtidSet", result.getString("executed"),
                        "purgedGtidSet", result.getString("purged")
                );
            }
            return Map.of("error", "GTID information unavailable");
        } catch (Exception e) {
            return Map.of("error", e.getMessage());
        }
    }

    public ReplicaCandidate getReplicaCandidate(String nodeName, String url) {
        boolean connected = checkConnection(url);
        Map<String, Object> replication = getReplicationStatus(url);
        Map<String, Object> gtid = getGtidInfo(url);
        boolean ioRunning = Boolean.TRUE.equals(replication.get("ioRunning"));
        boolean sqlRunning = Boolean.TRUE.equals(replication.get("sqlRunning"));
        String executedGtidSet = (String) gtid.get("executedGtidSet");

        return new ReplicaCandidate(nodeName, connected, ioRunning, sqlRunning, executedGtidSet
        );
    }

    public boolean isGtidSubset(String url, String firstGtid, String secondGtid) {

        String sql = "SELECT GTID_SUBSET(?, ?)";
        try (Connection connection = DriverManager.getConnection(url, username, password);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, firstGtid);
            statement.setString(2, secondGtid);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getBoolean(1);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("GTID comparison failed", e);
        }
        return false;
    }
}
