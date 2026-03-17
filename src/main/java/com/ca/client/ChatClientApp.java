package com.ca.client;

import com.ca.client.service.ChatClientConnection;
import com.ca.common.model.ChatMessage;
import com.ca.common.model.ChatSummary;
import com.ca.common.model.UserSummary;
import com.ca.common.net.ChatRequest;
import com.ca.common.net.ChatResponse;
import com.ca.common.net.RequestType;
import com.ca.common.net.ResponseType;
import com.ca.common.util.ConfigLoader;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.PasswordField;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

public class ChatClientApp extends Application {
    private static final DateTimeFormatter MESSAGE_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");

    private final ChatClientConnection connection = new ChatClientConnection();
    private final ObservableList<ChatSummary> chats = FXCollections.observableArrayList();
    private final ObservableList<String> visibleMessages = FXCollections.observableArrayList();
    private final ConcurrentMap<Long, ChatSummary> chatCache = new ConcurrentHashMap<>();

    private Stage stage;
    private Scene loginScene;
    private Scene chatScene;
    private UserSummary currentUser;
    private ChatSummary activeChat;

    private ListView<ChatSummary> chatListView;
    private ListView<String> messageListView;
    private Label activeChatLabel;
    private TextField usernameField;
    private PasswordField passwordField;
    private TextField messageField;

    @Override
    public void start(Stage primaryStage) {
        this.stage = primaryStage;
        Properties properties = ConfigLoader.load();
        String host = properties.getProperty("server.host", "127.0.0.1");
        int port = Integer.parseInt(properties.getProperty("server.port", "5555"));

        try {
            connection.setEventHandler(this::handleAsyncResponse);
            connection.connect(host, port);
        } catch (IOException exception) {
            showError("Unable to connect to the chat server", exception.getMessage());
            Platform.exit();
            return;
        }

        loginScene = buildLoginScene();
        chatScene = buildChatScene();

        stage.setTitle("Chat Application");
        stage.setScene(loginScene);
        stage.setWidth(1080);
        stage.setHeight(720);
        stage.show();
    }

    @Override
    public void stop() {
        connection.close();
    }

    private Scene buildLoginScene() {
        Label title = new Label("Real-Time Chat");
        title.getStyleClass().add("login-title");

        usernameField = new TextField();
        usernameField.setPromptText("Username");

        passwordField = new PasswordField();
        passwordField.setPromptText("Password");

        Button loginButton = new Button("Login");
        loginButton.setOnAction(event -> authenticate(RequestType.LOGIN));

        Button registerButton = new Button("Register");
        registerButton.getStyleClass().add("secondary-button");
        registerButton.setOnAction(event -> authenticate(RequestType.REGISTER));

        HBox actions = new HBox(10, loginButton, registerButton);
        actions.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(16,
            title,
            new Label("Connect with friends through private and group chats."),
            usernameField,
            passwordField,
            actions
        );
        card.getStyleClass().add("login-card");
        card.setMaxWidth(420);

        BorderPane root = new BorderPane(card);
        root.getStyleClass().add("login-root");
        BorderPane.setAlignment(card, Pos.CENTER);
        root.setPadding(new Insets(32));

        Scene scene = new Scene(root);
        scene.getStylesheets().add(getClass().getResource("/styles.css").toExternalForm());
        return scene;
    }

    private Scene buildChatScene() {
        chatListView = new ListView<>(chats);
        chatListView.getSelectionModel().selectedItemProperty().addListener((observable, oldChat, newChat) -> {
            if (newChat != null) {
                activeChat = newChat;
                activeChatLabel.setText(newChat.getDisplayName());
                loadHistory(newChat);
            }
        });

        Button refreshButton = new Button("Refresh");
        refreshButton.setOnAction(event -> refreshChats(null));

        Button privateButton = new Button("New Private Chat");
        privateButton.setOnAction(event -> openPrivateChatDialog());

        Button groupButton = new Button("New Group Chat");
        groupButton.getStyleClass().add("secondary-button");
        groupButton.setOnAction(event -> openGroupChatDialog());

        Button logoutButton = new Button("Logout");
        logoutButton.setOnAction(event -> logout());

        VBox leftPanel = new VBox(12,
            new Label("Chats"),
            chatListView,
            refreshButton,
            privateButton,
            groupButton,
            logoutButton
        );
        leftPanel.getStyleClass().add("sidebar");
        VBox.setVgrow(chatListView, Priority.ALWAYS);

        activeChatLabel = new Label("Select a chat");
        activeChatLabel.getStyleClass().add("chat-title");

        messageListView = new ListView<>(visibleMessages);
        VBox.setVgrow(messageListView, Priority.ALWAYS);

        messageField = new TextField();
        messageField.setPromptText("Type a message");
        messageField.setOnAction(event -> sendMessage());

        Button sendButton = new Button("Send");
        sendButton.setOnAction(event -> sendMessage());

        HBox composer = new HBox(10, messageField, sendButton);
        HBox.setHgrow(messageField, Priority.ALWAYS);

        VBox centerPanel = new VBox(12, activeChatLabel, messageListView, composer);
        centerPanel.getStyleClass().add("chat-panel");
        VBox.setVgrow(messageListView, Priority.ALWAYS);

        BorderPane root = new BorderPane();
        root.setLeft(leftPanel);
        root.setCenter(centerPanel);
        root.getStyleClass().add("chat-root");
        root.setPadding(new Insets(16));

        Scene scene = new Scene(root);
        scene.getStylesheets().add(getClass().getResource("/styles.css").toExternalForm());
        return scene;
    }

    private void authenticate(RequestType type) {
        String username = usernameField.getText();
        String password = passwordField.getText();
        runRequest(
            ChatRequest.of(type)
                .put("username", username)
                .put("password", password),
            response -> {
                if (!response.isSuccess()) {
                    showError("Authentication failed", response.getMessage());
                    return;
                }
                currentUser = (UserSummary) response.getData();
                stage.setScene(chatScene);
                stage.setTitle("Chat Application - " + currentUser.getUsername());
                refreshChats(null);
            }
        );
    }

    private void refreshChats(Long chatToSelect) {
        runRequest(ChatRequest.of(RequestType.LOAD_CHATS), response -> {
            if (!response.isSuccess()) {
                showError("Unable to load chats", response.getMessage());
                return;
            }
            @SuppressWarnings("unchecked")
            List<ChatSummary> loadedChats = (List<ChatSummary>) response.getData();
            chatCache.clear();
            loadedChats.forEach(chat -> chatCache.put(chat.getId(), chat));
            chats.setAll(loadedChats);

            Long desiredChatId = chatToSelect != null
                ? chatToSelect
                : activeChat != null ? activeChat.getId() : null;
            if (desiredChatId != null) {
                chats.stream()
                    .filter(chat -> chat.getId() == desiredChatId)
                    .findFirst()
                    .ifPresent(chat -> chatListView.getSelectionModel().select(chat));
            }
        });
    }

    private void loadHistory(ChatSummary chat) {
        runRequest(ChatRequest.of(RequestType.LOAD_HISTORY).put("chatId", chat.getId()), response -> {
            if (!response.isSuccess()) {
                showError("Unable to load chat history", response.getMessage());
                return;
            }
            @SuppressWarnings("unchecked")
            List<ChatMessage> messages = (List<ChatMessage>) response.getData();
            visibleMessages.setAll(messages.stream().map(this::formatMessage).collect(Collectors.toList()));
            if (!visibleMessages.isEmpty()) {
                messageListView.scrollTo(visibleMessages.size() - 1);
            }
        });
    }

    private void openPrivateChatDialog() {
        runRequest(ChatRequest.of(RequestType.LOAD_USERS), response -> {
            if (!response.isSuccess()) {
                showError("Unable to load users", response.getMessage());
                return;
            }
            @SuppressWarnings("unchecked")
            List<UserSummary> users = (List<UserSummary>) response.getData();
            if (users.isEmpty()) {
                showError("No users available", "Register another account to start a private chat.");
                return;
            }
            ChoiceDialog<UserSummary> dialog = new ChoiceDialog<>(users.getFirst(), users);
            dialog.setTitle("Private Chat");
            dialog.setHeaderText("Start a private chat");
            dialog.setContentText("Choose a user:");
            Optional<UserSummary> selected = dialog.showAndWait();
            selected.ifPresent(user -> runRequest(
                ChatRequest.of(RequestType.CREATE_PRIVATE_CHAT).put("userId", user.getId()),
                createResponse -> {
                    if (!createResponse.isSuccess()) {
                        showError("Unable to create chat", createResponse.getMessage());
                        return;
                    }
                    ChatSummary summary = (ChatSummary) createResponse.getData();
                    refreshChats(summary.getId());
                }
            ));
        });
    }

    private void openGroupChatDialog() {
        runRequest(ChatRequest.of(RequestType.LOAD_USERS), response -> {
            if (!response.isSuccess()) {
                showError("Unable to load users", response.getMessage());
                return;
            }
            @SuppressWarnings("unchecked")
            List<UserSummary> users = (List<UserSummary>) response.getData();
            if (users.isEmpty()) {
                showError("No users available", "Register more accounts to create a group chat.");
                return;
            }
            Dialog<GroupChatSelection> dialog = new Dialog<>();
            dialog.setTitle("New Group Chat");
            dialog.setHeaderText("Create a group conversation");

            ButtonType createType = new ButtonType("Create", ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(createType, ButtonType.CANCEL);

            TextField groupNameField = new TextField();
            groupNameField.setPromptText("Group name");

            ListView<UserSummary> userListView = new ListView<>(FXCollections.observableArrayList(users));
            userListView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
            userListView.setPrefHeight(240);

            VBox content = new VBox(12, new Label("Group name"), groupNameField, new Label("Members"), userListView);
            dialog.getDialogPane().setContent(content);

            dialog.setResultConverter(buttonType -> {
                if (buttonType == createType) {
                    return new GroupChatSelection(groupNameField.getText(), new ArrayList<>(userListView.getSelectionModel().getSelectedItems()));
                }
                return null;
            });

            Optional<GroupChatSelection> result = dialog.showAndWait();
            result.ifPresent(selection -> {
                ArrayList<Long> memberIds = selection.users().stream()
                    .map(UserSummary::getId)
                    .collect(Collectors.toCollection(ArrayList::new));
                runRequest(
                    ChatRequest.of(RequestType.CREATE_GROUP_CHAT)
                        .put("name", selection.groupName())
                        .put("memberIds", memberIds),
                    createResponse -> {
                        if (!createResponse.isSuccess()) {
                            showError("Unable to create group", createResponse.getMessage());
                            return;
                        }
                        ChatSummary summary = (ChatSummary) createResponse.getData();
                        refreshChats(summary.getId());
                    }
                );
            });
        });
    }

    private void sendMessage() {
        if (activeChat == null) {
            showError("No chat selected", "Choose a chat before sending a message.");
            return;
        }
        String content = messageField.getText();
        runRequest(
            ChatRequest.of(RequestType.SEND_MESSAGE)
                .put("chatId", activeChat.getId())
                .put("content", content),
            response -> {
                if (!response.isSuccess()) {
                    showError("Unable to send message", response.getMessage());
                    return;
                }
                ChatMessage message = (ChatMessage) response.getData();
                visibleMessages.add(formatMessage(message));
                messageField.clear();
                messageListView.scrollTo(visibleMessages.size() - 1);
            }
        );
    }

    private void logout() {
        runRequest(ChatRequest.of(RequestType.LOGOUT), response -> {
            currentUser = null;
            activeChat = null;
            chats.clear();
            chatCache.clear();
            visibleMessages.clear();
            usernameField.clear();
            passwordField.clear();
            activeChatLabel.setText("Select a chat");
            stage.setScene(loginScene);
            stage.setTitle("Chat Application");
        });
    }

    private void handleAsyncResponse(ChatResponse response) {
        Platform.runLater(() -> {
            if (!response.isSuccess() && response.getType() == ResponseType.ERROR) {
                showError("Connection issue", response.getMessage());
                return;
            }
            if (response.getType() == ResponseType.MESSAGE_DELIVERED) {
                ChatMessage message = (ChatMessage) response.getData();
                if (activeChat != null && activeChat.getId() == message.getChatId()) {
                    visibleMessages.add(formatMessage(message));
                    messageListView.scrollTo(visibleMessages.size() - 1);
                }
                refreshChats(message.getChatId());
            } else if (response.getType() == ResponseType.CHAT_CREATED) {
                ChatSummary summary = (ChatSummary) response.getData();
                refreshChats(summary.getId());
            }
        });
    }

    private void runRequest(ChatRequest request, java.util.function.Consumer<ChatResponse> onSuccess) {
        Thread worker = new Thread(() -> {
            try {
                ChatResponse response = connection.request(request);
                Platform.runLater(() -> onSuccess.accept(response));
            } catch (IOException | InterruptedException exception) {
                Platform.runLater(() -> showError("Request failed", exception.getMessage()));
                Thread.currentThread().interrupt();
            }
        }, "chat-client-request");
        worker.setDaemon(true);
        worker.start();
    }

    private String formatMessage(ChatMessage message) {
        return String.format("[%s] %s: %s", MESSAGE_TIME.format(message.getSentAt()), message.getSenderName(), message.getContent());
    }

    private void showError(String header, String content) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Chat Application");
        alert.setHeaderText(header);
        alert.setContentText(content);
        alert.showAndWait();
    }

    private record GroupChatSelection(String groupName, List<UserSummary> users) {
    }

    public static void main(String[] args) {
        launch(args);
    }
}
