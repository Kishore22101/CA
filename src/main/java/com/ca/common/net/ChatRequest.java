package com.ca.common.net;

import java.io.Serial;
import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

public class ChatRequest implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private final RequestType type;
    private final Map<String, Serializable> payload;

    public ChatRequest(RequestType type) {
        this(type, new HashMap<>());
    }

    public ChatRequest(RequestType type, Map<String, Serializable> payload) {
        this.type = type;
        this.payload = payload;
    }

    public static ChatRequest of(RequestType type) {
        return new ChatRequest(type);
    }

    public ChatRequest put(String key, Serializable value) {
        payload.put(key, value);
        return this;
    }

    public RequestType getType() {
        return type;
    }

    public Map<String, Serializable> getPayload() {
        return payload;
    }

    public String getString(String key) {
        Serializable value = payload.get(key);
        return value == null ? null : value.toString();
    }

    public Long getLong(String key) {
        Serializable value = payload.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(value.toString());
    }
}
