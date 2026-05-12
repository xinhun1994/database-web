package com.database.kafka;

import com.database.dto.ConnectionDTO;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// @AI-Begin s7M2p 20260512 @@Qoder
class KafkaClientPropertiesFactoryTest {

    @Test
    void buildBootstrapServers_multiBrokerAppendsDefaultPort() {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setHost("a:9092,b");
        dto.setPort(9092);
        assertEquals("a:9092,b:9092", KafkaClientPropertiesFactory.buildBootstrapServers(dto));
    }

    @Test
    void validateKafkaDynamicParams_invalidSaslUsers_throws() {
        Map<String, String> dp = new HashMap<>();
        dp.put("saslUsers", "not-json-array");
        assertThrows(IllegalArgumentException.class,
            () -> KafkaClientPropertiesFactory.validateKafkaDynamicParams(dp));
    }
}
// @AI-End s7M2p 20260512 @@Qoder
