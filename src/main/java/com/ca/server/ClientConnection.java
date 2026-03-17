package com.ca.server;

import com.ca.common.model.ChatMessage;
import com.ca.common.model.ChatSummary;
import com.ca.common.model.UserSummary;
import com.ca.common.net.ChatRequest;
import com.ca.common.net.ChatResponse;
import com.ca.common.net.ResponseType;
import com.ca.common.util.PasswordUtil;
import com.ca.server.persistence.ChatRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.net.Socket;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class ClientConnection implements Runnable {
    private static final Logger LOGGER = LoggerFactory.getLogger(ClientConnection.class);

    private final Socket socket;
    private final ChatRepository repository;
    private final SessionManager sessionManager;

    private ObjectOutputStream outputStream;
    private ObjectInputStream inputStream;
    private UserSummary currentUser;

    public ClientConnection(Socket socket, ChatRepository repository, SessionManager sessionManager) {
        this.socket = socket;
        this.repository = repository;
        this.sessionManager = sessionManager;
    }

    @Override
    public void run() {
        try (socket) {
            outputStream = new ObjectOutputStream(socket.getOutputStream());
            outputStream.flush();
            inputStream = new ObjectInputStream(socket.getInputStream());
            while (!socket.isClosed()) {
                Object payload = inputStream.readObject();
                if (payload instanceof ChatRequest request) {
                    handleRequest(request);
                }
            }
        } catch (EOFException exception) {
            LOGGER.info("Client disconnected: {}", socket.getRemoteSocketAddress());
        } catch (IOException | ClassNotFoundException exception) {
            LOGGER.error("Connection error", exception);
        } finally {
            if (currentUser != null) {
                sessionManager.unregister(currentUser.getId());
            }
        }
    }

    public synchronized void sendResponse(ChatResponse response) {
        try {
            outputStream.writeObject(response);
            outputStream.flush();
        } catch (IOException exception) {
            LOGGER.error("Failed to send response", exception);
        }
    }

    private void handleRequest(ChatRequest request) {
        try {
            switch (request.getType()) {
                case REGISTER -> handleRegister(request);
                case LOGIN -> handleLogin(request);
                case LOAD_CHATS -> handleLoadChats();
                case LOAD_USERS -> handleLoadUsers();
                case CREATE_PRIVATE_CHAT -> handleCreatePrivateChat(request);
                case CREATE_GROUP_CHAT -> handleCreateGroupChat(request);
                case LOAD_HISTORY -> handleLoadHistory(request);
                case SEND_MESSAGE -> handleSendMessage(request);
                case LOGOUT -> handleLogout();
            }
        } catch (SQLException exception) {
            sendResponse(ChatResponse.failure("Database error: " + exception.getMessage()));
        } catch (IllegalArgumentException exception) {
            sendResponse(ChatResponse.failure(exception.getMessage()));
        }
    }

    private void handleRegister(ChatRequest request) throws SQLException {
        String username = validateText(request.getString("username"), "Username");
        String password = validateText(request.getString("password"), "Password");
        UserSummary user = repository.registerUser(username, PasswordUtil.hash(password));
        currentUser = user;
        sessionManager.register(user.getId(), this);
        sendResponse(ChatResponse.success(ResponseType.AUTH_RESULT, "Registration successful", user));
    }

    private void handleLogin(ChatRequest request) throws SQLException {
        String username = validateText(request.getString("username"), "Username");
        String password = validateText(request.getString("password"), "Password");
        UserSummary user = repository.authenticate(username, PasswordUtil.hash(password));
        if (user == null) {
            sendResponse(ChatResponse.failure("Invalid username or password"));
            return;
        }
        currentUser = user;
        sessionManager.register(user.getId(), this);
        sendResponse(ChatResponse.success(ResponseType.AUTH_RESULT, "Login successful", user));
    }

    private void handleLoadChats() throws SQLException {
        ensureAuthenticated();
        ArrayList<ChatSummary> chats = new ArrayList<>(repository.loadChatsForUser(currentUser.getId()));
        sendResponse(ChatResponse.success(ResponseType.CHAT_LIST, "Chats loaded", chats));
    }

    private void handleLoadUsers() throws SQLException {
        ensureAuthenticated();
        ArrayList<UserSummary> users = new ArrayList<>(repository.loadUsersExcept(currentUser.getId()));
        sendResponse(ChatResponse.success(ResponseType.USER_LIST, "Users loaded", users));
    }

    private void handleCreatePrivateChat(ChatRequest request) throws SQLException {
        ensureAuthenticated();
        Long otherUserId = request.getLong("userId");
        if (otherUserId == null) {
            throw new IllegalArgumentException("A target user is required");
        }
        ChatSummary summary = repository.findOrCreatePrivateChat(currentUser.getId(), otherUserId);
        sendResponse(ChatResponse.success(ResponseType.ACK, "Private chat ready", summary));
        broadcastChatCreation(summary, repository.getChatMemberIds(summary.getId()), currentUser.getId());
    }

    private void handleCreateGroupChat(ChatRequest request) throws SQLException {
        ensureAuthenticated();
        String groupName = validateText(request.getString("name"), "Group name");
        Serializable rawMembers = request.getPayload().get("memberIds");
        if (!(rawMembers instanceof List<?> members) || members.isEmpty()) {
            throw new IllegalArgumentException("Select at least one member for the group");
        }
        List<Long> memberIds = new ArrayList<>();
        for (Object member : members) {
            if (member instanceof Number number) {
                memberIds.add(number.longValue());
            }
        }
        ChatSummary summary = repository.createGroupChat(groupName, currentUser.getId(), memberIds);
        sendResponse(ChatResponse.success(ResponseType.ACK, "Group chat created", summary));
        broadcastChatCreation(summary, repository.getChatMemberIds(summary.getId()), currentUser.getId());
    }

    private void handleLoadHistory(ChatRequest request) throws SQLException {
        ensureAuthenticated();
        Long chatId = request.getLong("chatId");
        if (chatId == null || !repository.isMember(chatId, currentUser.getId())) {
            throw new IllegalArgumentException("Chat not found");
        }
        ArrayList<ChatMessage> messages = new ArrayList<>(repository.loadMessages(chatId));
        sendResponse(ChatResponse.success(ResponseType.CHAT_HISTORY, "History loaded", messages));
    }

    private void handleSendMessage(ChatRequest request) throws SQLException {
        ensureAuthenticated();
        Long chatId = request.getLong("chatId");
        String content = validateText(request.getString("content"), "Message");
        if (chatId == null || !repository.isMember(chatId, currentUser.getId())) {
            throw new IllegalArgumentException("Chat not found");
        }
        ChatMessage message = repository.saveMessage(chatId, currentUser.getId(), content);
        sendResponse(ChatResponse.success(ResponseType.ACK, "Message sent", message));
        ChatResponse delivery = ChatResponse.success(ResponseType.MESSAGE_DELIVERED, "New message", message);
        for (ClientConnection connection : sessionManager.findActiveConnections(repository.getChatMemberIds(chatId))) {
            if (connection != this) {
                connection.sendResponse(delivery);
            }
        }
    }

    private void handleLogout() {
        if (currentUser != null) {
            sessionManager.unregister(currentUser.getId());
        }
        currentUser = null;
        sendResponse(ChatResponse.success(ResponseType.ACK, "Logged out", null));
    }

    private void broadcastChatCreation(ChatSummary summary, List<Long> memberIds, long actorUserId) {
        ChatResponse response = ChatResponse.success(ResponseType.CHAT_CREATED, "A new chat is available", summary);
        for (ClientConnection connection : sessionManager.findActiveConnections(memberIds)) {
            if (connection.currentUser != null && connection.currentUser.getId() != actorUserId) {
                connection.sendResponse(response);
            }
        }
    }

    private void ensureAuthenticated() {
        if (currentUser == null) {
            throw new IllegalArgumentException("You must log in first");
        }
    }

    private String validateText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " cannot be empty");
        }
        return value.trim();
    }
}
