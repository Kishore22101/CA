package com.ca.server;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class SessionManager {
    private final Map<Long, ClientConnection> activeConnections = new ConcurrentHashMap<>();

    public void register(long userId, ClientConnection connection) {
        activeConnections.put(userId, connection);
    }

    public void unregister(long userId) {
        activeConnections.remove(userId);
    }

    public Collection<ClientConnection> findActiveConnections(List<Long> userIds) {
        return userIds.stream()
            .map(activeConnections::get)
            .filter(connection -> connection != null)
            .collect(Collectors.toList());
    }
}
