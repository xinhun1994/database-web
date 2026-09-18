package com.database.service.impl;

import com.database.model.ConnectionConfig;
import com.database.model.ConnectionGroup;
import com.database.model.ConnectionGroupRelation;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.ConnectionGroupRelationRepository;
import com.database.repository.ConnectionGroupRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin Gp7Qr 20260918 Claude
/**
 * 回归测试：按连接反查分组后交给 Jackson 的必须是真实实体，不能是 Hibernate 代理。
 *
 * <p>历史故障：`GET /api/connection-group/by-connection/{id}` 返回 200 的半截 JSON，随后又追加
 * 一段 500，客户端拿到的是拼在一起的两段 JSON。原因是加载 connection_group_relation 时，
 * Hibernate 会为其 LAZY 的 group 关联建一个代理并注册进一级缓存；紧接着按 id 回查分组会命中
 * 同一个 key，原样返回那个未初始化代理。Jackson 按**运行时类**（代理子类）挑序列化器，于是枚举出
 * 代理自带的 hibernateLazyInitializer 属性，而 ByteBuddyInterceptor 无序列化器 → 报错。
 *
 * <p>注意：代理即使已被 getter 触发初始化，运行时类仍是代理子类，照样会踩这个坑；所以"再查一次"
 * 救不了，必须不产生代理（见 ConnectionGroupRepository#findByConnectionId 的写法）。
 */
@DataJpaTest
class ConnectionGroupProxySerializationTest {

    @Autowired
    private ConnectionGroupRepository groupRepository;

    @Autowired
    private ConnectionGroupRelationRepository relationRepository;

    @Autowired
    private ConnectionConfigRepository connectionRepository;

    @Autowired
    private TestEntityManager entityManager;

    /** 与 Spring MVC 实际使用的序列化器保持一致（会自动注册 JavaTimeModule 等 classpath 上的模块）。 */
    private final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json().build();

    @Test
    @DisplayName("按连接反查分组后序列化，不应泄漏 hibernateLazyInitializer")
    void serializesRealEntityInsteadOfHibernateProxy() throws Exception {
        ConnectionConfig connection = new ConnectionConfig();
        connection.setName("proxy-repro-conn");
        connection.setDatabaseType("mysql");
        connection.setHost("127.0.0.1");
        connection.setPort(3306);
        connection.setDatabase("demo");
        connection.setUsername("root");
        connection.setPassword("secret");
        connection = connectionRepository.save(connection);

        ConnectionGroup group = new ConnectionGroup();
        group.setName("proxy-repro-group");
        group.setDescription("回归用分组");
        group = groupRepository.save(group);

        ConnectionGroupRelation relation = new ConnectionGroupRelation();
        relation.setGroupId(group.getId());
        relation.setConnectionId(connection.getId());
        relationRepository.save(relation);

        // 清空一级缓存，模拟真实请求从库里从零加载
        entityManager.flush();
        entityManager.clear();

        ConnectionGroupServiceImpl service = new ConnectionGroupServiceImpl(
                groupRepository, relationRepository, connectionRepository);
        List<ConnectionGroup> groups = service.findGroupsByConnectionId(connection.getId());

        assertEquals(1, groups.size());
        assertEquals("proxy-repro-group", groups.get(0).getName());
        // 关键断言：服务层不得漏出代理（否则只有实体上的 @JsonIgnoreProperties 在兜底，
        // 换个序列化器或关掉 OSIV 就会再次出问题）
        assertSame(ConnectionGroup.class, groups.get(0).getClass(),
                "服务层返回了 Hibernate 代理：" + groups.get(0).getClass().getName());

        String json = objectMapper.writeValueAsString(groups);
        assertFalse(json.contains("hibernateLazyInitializer"),
                "序列化结果泄漏了 Hibernate 代理内部字段：" + json);
    }

    @Test
    @DisplayName("未经初始化的代理也能安全序列化（实体上的兜底注解生效）")
    void serializesUninitializedProxySafely() throws Exception {
        ConnectionGroup group = new ConnectionGroup();
        group.setName("proxy-guard-group");
        group = groupRepository.save(group);

        entityManager.flush();
        entityManager.clear();

        // getReference 直接给出未初始化的代理，用于验证序列化层的兜底
        ConnectionGroup proxy = entityManager.getEntityManager()
                .getReference(ConnectionGroup.class, group.getId());

        String json = objectMapper.writeValueAsString(proxy);
        assertFalse(json.contains("hibernateLazyInitializer"), "代理内部字段泄漏：" + json);
        assertTrue(json.contains("proxy-guard-group"), "代理未按真实实体序列化：" + json);
    }
}
// @AI-End Gp7Qr 20260918 Claude
