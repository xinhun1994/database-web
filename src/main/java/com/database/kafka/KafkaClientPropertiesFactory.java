package com.database.kafka;

import com.database.dto.ConnectionDTO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 根据连接 DTO 构建 Kafka Admin / Consumer / Producer 公共属性。
 */
public final class KafkaClientPropertiesFactory {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private KafkaClientPropertiesFactory() {
    }

    // @AI-Begin k7n2p 20260512 @@Qoder
    public static String buildBootstrapServers(ConnectionDTO dto) {
        if (dto.getHost() == null || dto.getHost().trim().isEmpty()) {
            throw new IllegalArgumentException("主机地址不能为空");
        }
        String host = dto.getHost().trim();
        int defaultPort = dto.getPort() != null ? dto.getPort() : 9092;
        if (host.contains(",")) {
            List<String> parts = new ArrayList<>();
            for (String raw : host.split(",")) {
                String part = raw.trim();
                if (part.isEmpty()) {
                    continue;
                }
                if (hasNumericPortSuffix(part)) {
                    parts.add(part);
                } else {
                    parts.add(part + ":" + defaultPort);
                }
            }
            if (parts.isEmpty()) {
                throw new IllegalArgumentException("主机地址不能为空");
            }
            return String.join(",", parts);
        }
        if (hasNumericPortSuffix(host)) {
            return host;
        }
        return host + ":" + defaultPort;
    }

    private static boolean hasNumericPortSuffix(String hostWithMaybePort) {
        int lastColon = hostWithMaybePort.lastIndexOf(':');
        if (lastColon <= 0 || lastColon >= hostWithMaybePort.length() - 1) {
            return false;
        }
        String portPart = hostWithMaybePort.substring(lastColon + 1);
        return !portPart.isEmpty() && portPart.chars().allMatch(Character::isDigit);
    }

    /**
     * @param saslUserIndex 可为 null，表示默认用户（saslUsers[0] 或 database/password 兜底）
     */
    public static Properties buildClientProperties(ConnectionDTO dto, Integer saslUserIndex) {
        Properties props = new Properties();
        fillClientCommon(props, dto, saslUserIndex);
        props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, "30000");
        props.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, "30000");
        return props;
    }

    // @AI-Begin g1X8v 20260512 @@Qoder
    /**
     * Producer 专用属性（字符串序列化）。
     */
    public static Properties buildProducerProperties(ConnectionDTO dto, Integer saslUserIndex) {
        Properties props = new Properties();
        fillClientCommon(props, dto, saslUserIndex);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.LINGER_MS_CONFIG, "0");
        return props;
    }

    /**
     * Consumer 专用属性（字符串反序列化）。
     */
    public static Properties buildConsumerProperties(ConnectionDTO dto, Integer saslUserIndex, String groupId) {
        Properties props = new Properties();
        fillClientCommon(props, dto, saslUserIndex);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG, "500");
        return props;
    }

    /**
     * 校验 Kafka 连接中的 dynamicParams（含 saslUsers JSON 数组）。
     */
    public static void validateKafkaDynamicParams(Map<String, String> dynamicParams) {
        if (dynamicParams == null) {
            return;
        }
        parseSaslUsers(dynamicParams);
    }

    private static void fillClientCommon(Properties props, ConnectionDTO dto, Integer saslUserIndex) {
        String bootstrap = buildBootstrapServers(dto);
        props.put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        props.put(CommonClientConfigs.CLIENT_ID_CONFIG, resolveClientId(dto));

        Map<String, String> dp = dto.getDynamicParams();
        String securityProtocol = getParam(dp, "securityProtocol");
        if (securityProtocol == null || securityProtocol.isEmpty()) {
            securityProtocol = needsSasl(dto, dp, saslUserIndex) ? "SASL_PLAINTEXT" : "PLAINTEXT";
        }
        props.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, securityProtocol);

        copyIfPresent(props, dp, "ssl.truststore.location", "sslTruststoreLocation");
        copyIfPresent(props, dp, "ssl.truststore.password", "sslTruststorePassword");
        copyIfPresent(props, dp, "ssl.keystore.location", "sslKeystoreLocation");
        copyIfPresent(props, dp, "ssl.keystore.password", "sslKeystorePassword");
        copyIfPresent(props, dp, "ssl.endpoint.identification.algorithm", "sslEndpointIdentificationAlgorithm");

        SaslCredentials creds = resolveSaslCredentials(dto, dp, saslUserIndex);
        if (creds != null && creds.username != null && !creds.username.isEmpty()) {
            String mechanism = creds.mechanism != null && !creds.mechanism.isEmpty()
                ? creds.mechanism
                : "SCRAM-SHA-512";
            props.put(SaslConfigs.SASL_MECHANISM, mechanism);
            props.put(SaslConfigs.SASL_JAAS_CONFIG, buildJaasConfig(mechanism, creds.username, creds.password == null ? "" : creds.password));
        }
    }
    // @AI-End g1X8v 20260512 @@Qoder

    private static boolean needsSasl(ConnectionDTO dto, Map<String, String> dp, Integer saslUserIndex) {
        if (dp != null) {
            String sp = getParam(dp, "securityProtocol");
            if (sp != null && sp.startsWith("SASL")) {
                return true;
            }
            if (dp.containsKey("saslUsers") && dp.get("saslUsers") != null && !dp.get("saslUsers").trim().isEmpty()) {
                return true;
            }
        }
        String u = firstNonBlank(dto.getDatabase(), dto.getUsername());
        return u != null && !u.isEmpty();
    }

    private static String resolveClientId(ConnectionDTO dto) {
        Map<String, String> dp = dto.getDynamicParams();
        String id = getParam(dp, "clientId");
        if (id != null && !id.isEmpty()) {
            return id;
        }
        return "database-web-admin";
    }

    private static void copyIfPresent(Properties props, Map<String, String> dp, String kafkaKey, String dynamicKey) {
        String v = getParam(dp, dynamicKey);
        if (v != null && !v.isEmpty()) {
            props.put(kafkaKey, v);
        }
    }

    private static String getParam(Map<String, String> dp, String key) {
        if (dp == null) {
            return null;
        }
        return dp.get(key);
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.trim().isEmpty()) {
            return a.trim();
        }
        if (b != null && !b.trim().isEmpty()) {
            return b.trim();
        }
        return null;
    }

    private static SaslCredentials resolveSaslCredentials(ConnectionDTO dto, Map<String, String> dp, Integer saslUserIndex) {
        List<Map<String, Object>> users = parseSaslUsers(dp);
        int index = saslUserIndex != null ? saslUserIndex : 0;
        if (!users.isEmpty()) {
            if (index < 0 || index >= users.size()) {
                throw new IllegalArgumentException("saslUserIndex 超出范围: " + index);
            }
            Map<String, Object> u = users.get(index);
            String username = stringVal(u.get("username"));
            String password = stringVal(u.get("password"));
            String mechanism = stringVal(u.get("saslMechanism"));
            return new SaslCredentials(username, password, mechanism);
        }
        String username = firstNonBlank(dto.getDatabase(), dto.getUsername());
        String password = dto.getPassword() != null ? dto.getPassword() : "";
        if (username == null || username.isEmpty()) {
            return null;
        }
        String mechanism = getParam(dp, "saslMechanism");
        return new SaslCredentials(username, password, mechanism);
    }

    private static List<Map<String, Object>> parseSaslUsers(Map<String, String> dp) {
        if (dp == null) {
            return List.of();
        }
        String raw = dp.get("saslUsers");
        if (raw == null || raw.trim().isEmpty()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(raw.trim(), new TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception e) {
            throw new IllegalArgumentException("dynamicParams.saslUsers 不是合法的 JSON 数组: " + e.getMessage());
        }
    }

    private static String stringVal(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static String buildJaasConfig(String mechanism, String username, String password) {
        String escapedUser = jaasEscape(username);
        String escapedPass = jaasEscape(password);
        String m = mechanism == null ? "" : mechanism.toUpperCase();
        if (m.contains("PLAIN")) {
            return "org.apache.kafka.common.security.plain.PlainLoginModule required username=\"" + escapedUser
                + "\" password=\"" + escapedPass + "\";";
        }
        return "org.apache.kafka.common.security.scram.ScramLoginModule required username=\"" + escapedUser
            + "\" password=\"" + escapedPass + "\";";
    }

    private static String jaasEscape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static final class SaslCredentials {
        final String username;
        final String password;
        final String mechanism;

        SaslCredentials(String username, String password, String mechanism) {
            this.username = username;
            this.password = password;
            this.mechanism = mechanism;
        }
    }
    // @AI-End k7n2p 20260512 @@Qoder
}
