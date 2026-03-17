package com.ca.server.persistence;

import com.ca.common.model.ChatMessage;
import com.ca.common.model.ChatSummary;
import com.ca.common.model.UserSummary;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class ChatRepository {
    private final DatabaseManager databaseManager;

    public ChatRepository(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
    }

    public UserSummary registerUser(String username, String passwordHash) throws SQLException {
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                 "INSERT INTO users(username, password_hash) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, username);
            statement.setString(2, passwordHash);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return new UserSummary(keys.getLong(1), username);
                }
                throw new SQLException("User id was not generated");
            }
        }
    }

    public UserSummary authenticate(String username, String passwordHash) throws SQLException {
        String sql = "SELECT id, username FROM users WHERE username = ? AND password_hash = ?";
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            statement.setString(2, passwordHash);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return new UserSummary(resultSet.getLong("id"), resultSet.getString("username"));
                }
                return null;
            }
        }
    }

    public List<UserSummary> loadUsersExcept(long currentUserId) throws SQLException {
        List<UserSummary> users = new ArrayList<>();
        String sql = "SELECT id, username FROM users WHERE id <> ? ORDER BY username";
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, currentUserId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    users.add(new UserSummary(resultSet.getLong("id"), resultSet.getString("username")));
                }
            }
        }
        return users;
    }

    public List<ChatSummary> loadChatsForUser(long userId) throws SQLException {
        List<ChatSummary> chats = new ArrayList<>();
        String sql = """
            SELECT c.id,
                   c.is_group,
                   COALESCE(c.name, MAX(CASE WHEN u.id <> ? THEN u.username END)) AS display_name
            FROM chats c
            JOIN chat_members member ON member.chat_id = c.id
            JOIN chat_members all_members ON all_members.chat_id = c.id
            JOIN users u ON u.id = all_members.user_id
            WHERE member.user_id = ?
            GROUP BY c.id, c.is_group, c.name
            ORDER BY c.created_at DESC
            """;
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            statement.setLong(2, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String displayName = resultSet.getString("display_name");
                    if (displayName == null || displayName.isBlank()) {
                        displayName = "Direct Chat";
                    }
                    chats.add(new ChatSummary(resultSet.getLong("id"), displayName, resultSet.getBoolean("is_group")));
                }
            }
        }
        return chats;
    }

    public List<ChatMessage> loadMessages(long chatId) throws SQLException {
        List<ChatMessage> messages = new ArrayList<>();
        String sql = """
            SELECT m.id, m.chat_id, m.sender_id, u.username, m.content, m.created_at
            FROM messages m
            JOIN users u ON u.id = m.sender_id
            WHERE m.chat_id = ?
            ORDER BY m.created_at ASC, m.id ASC
            """;
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, chatId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    messages.add(mapMessage(resultSet));
                }
            }
        }
        return messages;
    }

    public ChatSummary findOrCreatePrivateChat(long userId, long otherUserId) throws SQLException {
        String findSql = """
            SELECT c.id, u.username AS display_name
            FROM chats c
            JOIN chat_members cm1 ON cm1.chat_id = c.id AND cm1.user_id = ?
            JOIN chat_members cm2 ON cm2.chat_id = c.id AND cm2.user_id = ?
            JOIN users u ON u.id = ?
            WHERE c.is_group = FALSE
              AND (SELECT COUNT(*) FROM chat_members cm WHERE cm.chat_id = c.id) = 2
            LIMIT 1
            """;
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement findStatement = connection.prepareStatement(findSql)) {
            findStatement.setLong(1, userId);
            findStatement.setLong(2, otherUserId);
            findStatement.setLong(3, otherUserId);
            try (ResultSet resultSet = findStatement.executeQuery()) {
                if (resultSet.next()) {
                    return new ChatSummary(resultSet.getLong("id"), resultSet.getString("display_name"), false);
                }
            }
        }

        try (Connection connection = databaseManager.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long chatId;
                try (PreparedStatement createChat = connection.prepareStatement(
                    "INSERT INTO chats(name, is_group, created_by) VALUES (NULL, FALSE, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    createChat.setLong(1, userId);
                    createChat.executeUpdate();
                    try (ResultSet keys = createChat.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Chat id was not generated");
                        }
                        chatId = keys.getLong(1);
                    }
                }

                try (PreparedStatement memberStatement = connection.prepareStatement(
                    "INSERT INTO chat_members(chat_id, user_id) VALUES (?, ?)")) {
                    memberStatement.setLong(1, chatId);
                    memberStatement.setLong(2, userId);
                    memberStatement.addBatch();
                    memberStatement.setLong(1, chatId);
                    memberStatement.setLong(2, otherUserId);
                    memberStatement.addBatch();
                    memberStatement.executeBatch();
                }

                connection.commit();
                return new ChatSummary(chatId, loadUsername(connection, otherUserId), false);
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public ChatSummary createGroupChat(String name, long creatorId, List<Long> memberIds) throws SQLException {
        Set<Long> uniqueMembers = new LinkedHashSet<>(memberIds);
        uniqueMembers.add(creatorId);
        try (Connection connection = databaseManager.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long chatId;
                try (PreparedStatement createChat = connection.prepareStatement(
                    "INSERT INTO chats(name, is_group, created_by) VALUES (?, TRUE, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    createChat.setString(1, name);
                    createChat.setLong(2, creatorId);
                    createChat.executeUpdate();
                    try (ResultSet keys = createChat.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Chat id was not generated");
                        }
                        chatId = keys.getLong(1);
                    }
                }

                try (PreparedStatement memberStatement = connection.prepareStatement(
                    "INSERT INTO chat_members(chat_id, user_id) VALUES (?, ?)")) {
                    for (Long memberId : uniqueMembers) {
                        memberStatement.setLong(1, chatId);
                        memberStatement.setLong(2, memberId);
                        memberStatement.addBatch();
                    }
                    memberStatement.executeBatch();
                }

                connection.commit();
                return new ChatSummary(chatId, name, true);
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public ChatMessage saveMessage(long chatId, long senderId, String content) throws SQLException {
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                 "INSERT INTO messages(chat_id, sender_id, content) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, chatId);
            statement.setLong(2, senderId);
            statement.setString(3, content);
            statement.executeUpdate();

            long messageId;
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Message id was not generated");
                }
                messageId = keys.getLong(1);
            }

            String sql = """
                SELECT m.id, m.chat_id, m.sender_id, u.username, m.content, m.created_at
                FROM messages m
                JOIN users u ON u.id = m.sender_id
                WHERE m.id = ?
                """;
            try (PreparedStatement findStatement = connection.prepareStatement(sql)) {
                findStatement.setLong(1, messageId);
                try (ResultSet resultSet = findStatement.executeQuery()) {
                    if (resultSet.next()) {
                        return mapMessage(resultSet);
                    }
                }
            }
        }
        throw new SQLException("Message could not be retrieved after save");
    }

    public List<Long> getChatMemberIds(long chatId) throws SQLException {
        List<Long> memberIds = new ArrayList<>();
        String sql = "SELECT user_id FROM chat_members WHERE chat_id = ?";
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, chatId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    memberIds.add(resultSet.getLong("user_id"));
                }
            }
        }
        return memberIds;
    }

    public boolean isMember(long chatId, long userId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM chat_members WHERE chat_id = ? AND user_id = ?";
        try (Connection connection = databaseManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, chatId);
            statement.setLong(2, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getInt(1) > 0;
                }
            }
        }
        return false;
    }

    private String loadUsername(Connection connection, long userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT username FROM users WHERE id = ?")) {
            statement.setLong(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getString("username");
                }
                throw new SQLException("User does not exist: " + userId);
            }
        }
    }

    private ChatMessage mapMessage(ResultSet resultSet) throws SQLException {
        Timestamp timestamp = resultSet.getTimestamp("created_at");
        return new ChatMessage(
            resultSet.getLong("id"),
            resultSet.getLong("chat_id"),
            resultSet.getLong("sender_id"),
            resultSet.getString("username"),
            resultSet.getString("content"),
            timestamp.toLocalDateTime()
        );
    }
}
