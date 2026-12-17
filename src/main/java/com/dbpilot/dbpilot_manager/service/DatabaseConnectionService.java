package com.dbpilot.dbpilot_manager.service;


import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;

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

}
