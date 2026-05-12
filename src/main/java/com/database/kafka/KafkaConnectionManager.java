package com.database.kafka;

import com.database.dto.ConnectionDTO;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按 connectionId + SASL 用户下标缓存 Kafka AdminClient，连接更新/删除时需 evict。
 */
@Component
@Slf4j
public class KafkaConnectionManager {

    // @AI-Begin p4r9t 20260512 @@Qoder
    private final Map<String, AdminClient> adminClients = new ConcurrentHashMap<>();
    private final Map<String, KafkaProducer<String, String>> producers = new ConcurrentHashMap<>();

    private static String cacheKey(long connectionId, int saslUserIndex) {
        return connectionId + ":" + saslUserIndex;
    }

    public AdminClient getAdminClient(ConnectionDTO dto, long connectionId, int saslUserIndex) {
        String key = cacheKey(connectionId, saslUserIndex);
        return adminClients.computeIfAbsent(key, k -> {
            log.debug("创建 Kafka AdminClient: {}", key);
            return AdminClient.create(KafkaClientPropertiesFactory.buildClientProperties(dto, saslUserIndex));
        });
    }

    public KafkaProducer<String, String> getProducer(ConnectionDTO dto, long connectionId, int saslUserIndex) {
        String key = cacheKey(connectionId, saslUserIndex);
        return producers.computeIfAbsent(key, k -> {
            log.debug("创建 KafkaProducer: {}", key);
            return new KafkaProducer<>(KafkaClientPropertiesFactory.buildProducerProperties(dto, saslUserIndex));
        });
    }

    public void evict(long connectionId) {
        Iterator<Map.Entry<String, AdminClient>> it = adminClients.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, AdminClient> e = it.next();
            if (e.getKey().startsWith(connectionId + ":")) {
                it.remove();
                closeQuietly(e.getValue());
            }
        }
        Iterator<Map.Entry<String, KafkaProducer<String, String>>> pit = producers.entrySet().iterator();
        while (pit.hasNext()) {
            Map.Entry<String, KafkaProducer<String, String>> e = pit.next();
            if (e.getKey().startsWith(connectionId + ":")) {
                pit.remove();
                closeProducerQuietly(e.getValue());
            }
        }
    }

    private void closeProducerQuietly(KafkaProducer<String, String> producer) {
        if (producer == null) {
            return;
        }
        try {
            producer.close();
        } catch (Exception ex) {
            log.warn("关闭 KafkaProducer 失败: {}", ex.getMessage());
        }
    }

    private void closeQuietly(AdminClient client) {
        if (client == null) {
            return;
        }
        try {
            client.close();
        } catch (Exception ex) {
            log.warn("关闭 AdminClient 失败: {}", ex.getMessage());
        }
    }
    // @AI-End p4r9t 20260512 @@Qoder
}
