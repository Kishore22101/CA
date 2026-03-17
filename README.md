# Chat Application

Real-time chat application built with Java sockets, JavaFX, and MySQL.

## Description

This project provides a real-time desktop chat system where users can register, log in, create private or group conversations, and view persistent message history. The backend uses Java sockets for low-latency message delivery, and chat data is stored in a relational database schema.

## Features

- User registration and login
- Private chat creation between two users
- Group chat creation with multiple members
- Persistent message history stored in MySQL
- Real-time delivery for online users through socket sessions

## Tech Stack

- Java 21
- JavaFX
- MySQL 8+
- Maven

## Project Structure

- `com.ca.common`: shared DTOs and request/response protocol
- `com.ca.server`: socket server, JDBC repository, session handling
- `com.ca.client`: JavaFX desktop client

## Setup

1. Ensure Java 21 is installed.
2. Start the server:
   ```powershell
   java -cp "target/classes;%USERPROFILE%\.m2\repository\com\h2database\h2\2.2.224\h2-2.2.224.jar;%USERPROFILE%\.m2\repository\org\slf4j\slf4j-api\2.0.12\slf4j-api-2.0.12.jar;%USERPROFILE%\.m2\repository\org\slf4j\slf4j-simple\2.0.12\slf4j-simple-2.0.12.jar" com.ca.server.ChatServerMain
   ```
3. Start the JavaFX client in a separate terminal:
   ```powershell
   java --module-path "%USERPROFILE%\.m2\repository\org\openjfx\javafx-base\21.0.2\javafx-base-21.0.2.jar;%USERPROFILE%\.m2\repository\org\openjfx\javafx-base\21.0.2\javafx-base-21.0.2-win.jar;%USERPROFILE%\.m2\repository\org\openjfx\javafx-graphics\21.0.2\javafx-graphics-21.0.2.jar;%USERPROFILE%\.m2\repository\org\openjfx\javafx-graphics\21.0.2\javafx-graphics-21.0.2-win.jar;%USERPROFILE%\.m2\repository\org\openjfx\javafx-controls\21.0.2\javafx-controls-21.0.2.jar;%USERPROFILE%\.m2\repository\org\openjfx\javafx-controls\21.0.2\javafx-controls-21.0.2-win.jar" --add-modules javafx.controls,javafx.graphics -cp target/classes com.ca.client.ChatClientApp
   ```

The server initializes the schema automatically on startup.

## Default Configuration

The default `application.properties` points to:

- Database: `jdbc:h2:file:./data/chat_app`
- Server host: `127.0.0.1`
- Server port: `5555`

## Notes

- Passwords are stored as SHA-256 hashes.
- Message history is loaded from MySQL when a chat is opened.
- If JavaFX runtime issues appear, verify you are using a full JDK and Maven can download JavaFX artifacts.
