package com.ca.client.service;

import com.ca.common.net.ChatRequest;
import com.ca.common.net.ChatResponse;
import com.ca.common.net.ResponseType;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;

public class ChatClientConnection {
    private final BlockingQueue<ChatResponse> pendingResponses = new LinkedBlockingQueue<>();

    private Socket socket;
    private ObjectOutputStream outputStream;
    private ObjectInputStream inputStream;
    private Consumer<ChatResponse> eventHandler = response -> { };

    public void connect(String host, int port) throws IOException {
        socket = new Socket(host, port);
        outputStream = new ObjectOutputStream(socket.getOutputStream());
        outputStream.flush();
        inputStream = new ObjectInputStream(socket.getInputStream());
        Thread readerThread = new Thread(this::readLoop, "chat-client-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    public void setEventHandler(Consumer<ChatResponse> eventHandler) {
        this.eventHandler = Objects.requireNonNull(eventHandler);
    }

    public synchronized ChatResponse request(ChatRequest request) throws IOException, InterruptedException {
        outputStream.writeObject(request);
        outputStream.flush();
        return pendingResponses.take();
    }

    public void close() {
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }

    private void readLoop() {
        try {
            while (socket != null && !socket.isClosed()) {
                Object payload = inputStream.readObject();
                if (payload instanceof ChatResponse response) {
                    if (response.getType() == ResponseType.MESSAGE_DELIVERED || response.getType() == ResponseType.CHAT_CREATED) {
                        eventHandler.accept(response);
                    } else {
                        pendingResponses.offer(response);
                    }
                }
            }
        } catch (EOFException ignored) {
        } catch (IOException | ClassNotFoundException exception) {
            eventHandler.accept(ChatResponse.failure("Connection closed: " + exception.getMessage()));
        }
    }
}
