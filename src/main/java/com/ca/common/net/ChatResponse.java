package com.ca.common.net;

import java.io.Serial;
import java.io.Serializable;

public class ChatResponse implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private final boolean success;
    private final ResponseType type;
    private final String message;
    private final Serializable data;

    public ChatResponse(boolean success, ResponseType type, String message, Serializable data) {
        this.success = success;
        this.type = type;
        this.message = message;
        this.data = data;
    }

    public static ChatResponse success(ResponseType type, String message, Serializable data) {
        return new ChatResponse(true, type, message, data);
    }

    public static ChatResponse failure(String message) {
        return new ChatResponse(false, ResponseType.ERROR, message, null);
    }

    public boolean isSuccess() {
        return success;
    }

    public ResponseType getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public Serializable getData() {
        return data;
    }
}
