package com.rolandoepdw.repdchat.protocol;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatMessageTest {

    @Test
    void messageRoundTripPreservesTypeUserTextAndTimestamp() throws Exception {
        Instant instant = Instant.parse("2026-01-02T03:04:05.123Z");
        ChatMessage original = ChatMessage.ofMessage("ana", "hello server", instant);

        ChatMessage copy = roundTrip(original);

        assertEquals(original, copy);
        assertEquals(ChatMessage.Type.MESSAGE, copy.getType());
        assertFalse(copy.isSystem());
        assertEquals("ana", copy.getUser());
        assertEquals("hello server", copy.getText());
        assertEquals(instant, copy.getTimestamp());
        assertEquals(1L, ObjectStreamClass.lookup(ChatMessage.class).getSerialVersionUID());
    }

    @Test
    void systemMessageRoundTripPreservesType() throws Exception {
        ChatMessage original = ChatMessage.system("server started");

        ChatMessage copy = roundTrip(original);

        assertEquals(original, copy);
        assertEquals(ChatMessage.Type.SYSTEM, copy.getType());
        assertTrue(copy.isSystem());
        assertNull(copy.getUser());
        assertEquals("server started", copy.getText());
        assertNotNull(copy.getTimestamp());
    }

    private static ChatMessage roundTrip(ChatMessage message) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(message);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (ChatMessage) in.readObject();
        }
    }
}
