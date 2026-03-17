package com.ca.server;

import com.ca.common.util.ConfigLoader;
import com.ca.server.persistence.ChatRepository;
import com.ca.server.persistence.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.SQLException;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ChatServer {
    private static final Logger LOGGER = LoggerFactory.getLogger(ChatServer.class);

    private final int port;
    private final DatabaseManager databaseManager;
    private final ChatRepository repository;
    private final SessionManager sessionManager;
    private final ExecutorService executorService;

    public ChatServer() {
        Properties properties = ConfigLoader.load();
        this.port = Integer.parseInt(properties.getProperty("server.port", "5555"));
        this.databaseManager = new DatabaseManager();
        this.repository = new ChatRepository(databaseManager);
        this.sessionManager = new SessionManager();
        this.executorService = Executors.newCachedThreadPool();
    }

    public void start() throws IOException, SQLException {
        databaseManager.initializeSchema();
        try (ServerSocket serverSocket = new ServerSocket(port)) {
            LOGGER.info("Chat server listening on port {}", port);
            while (true) {
                Socket socket = serverSocket.accept();
                executorService.submit(new ClientConnection(socket, repository, sessionManager));
            }
        }
    }
}
