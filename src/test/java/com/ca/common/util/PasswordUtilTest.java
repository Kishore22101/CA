package com.ca.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PasswordUtilTest {
    @Test
    void hashShouldBeDeterministic() {
        String first = PasswordUtil.hash("secret");
        String second = PasswordUtil.hash("secret");

        assertEquals(first, second);
        assertEquals(64, first.length());
    }

    @Test
    void hashShouldChangeWhenPasswordChanges() {
        assertNotEquals(PasswordUtil.hash("secret"), PasswordUtil.hash("other"));
    }
}
