package com.ca.common.model;

import java.io.Serializable;

public class ChatSummary implements Serializable {
    private static final long serialVersionUID = 1L;

    private final long id;
    private final String displayName;
    private final boolean group;

    public ChatSummary(long id, String displayName, boolean group) {
        this.id = id;
        this.displayName = displayName;
        this.group = group;
    }

    public long getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isGroup() {
        return group;
    }

    @Override
    public String toString() {
        return group ? displayName + " [Group]" : displayName;
    }
}
