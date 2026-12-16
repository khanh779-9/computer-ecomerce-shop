package com.techzone.computer.config;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.SerializationException;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RedisConfigTest {

    @Test
    void cacheSerializerRoundTripsApplicationValues() {
        var serializer = new RedisConfig().cacheValueSerializer();
        AllowedValue value = new AllowedValue("product", 7L);

        byte[] serialized = serializer.serialize(value);
        Object restored = serializer.deserialize(serialized);

        AllowedValue restoredValue = assertInstanceOf(AllowedValue.class, restored);
        assertEquals(value, restoredValue);
    }

    @Test
    void cacheSerializerRoundTripsApplicationCollections() {
        var serializer = new RedisConfig().cacheValueSerializer();
        List<AllowedValue> value = List.of(new AllowedValue("product", 8L));

        byte[] serialized = serializer.serialize(value);
        Object restored = serializer.deserialize(serialized);

        assertEquals(value, restored);
    }

    @Test
    void cacheSerializerRejectsUnapprovedTypeIds() {
        var serializer = new RedisConfig().cacheValueSerializer();
        byte[] malicious = "[\"java.io.File\",\"C:\\\\Windows\\\\Temp\"]"
                .getBytes(StandardCharsets.UTF_8);

        assertThrows(SerializationException.class, () -> serializer.deserialize(malicious));
    }

    private record AllowedValue(String type, Long id) {
    }
}
