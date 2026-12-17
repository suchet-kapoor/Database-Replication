package com.dbpilot.dbpilot_manager.service;


import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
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
}