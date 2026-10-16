package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.model.ConnectionConfig;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;

import java.lang.reflect.Method;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

// @AI-Begin Rd8Kx 20261009 Claude Code
/**
 * 各业务服务私有的 convertToDTO(ConnectionConfig) 都会产出用于建立物理连接的 ConnectionDTO，
 * 必须拷贝 Oracle 的连接方式(connectType)与登录身份(oracleLoginRole)，
 * 否则 SERVICE_NAME 会被兜底成 SID、SYSDBA/SYSOPER 会静默退化为普通登录。
 */
class ConnectionConfigToDtoMappingTest {

    static Stream<Class<?>> services() {
        return Stream.of(
                QueryServiceImpl.class,
                StatisticsQueryServiceImpl.class,
                DatabaseObjectServiceImpl.class,
                BatchExecutionServiceImpl.class,
                com.database.service.ai.impl.SQLOptimizationServiceImpl.class);
    }

    @ParameterizedTest
    @MethodSource("services")
    void convertToDTO应拷贝Oracle连接方式与登录身份(Class<?> serviceClass) throws Exception {
        // CALLS_REAL_METHODS：不经过构造器，被测方法只读取入参，不触碰实例依赖
        Object service = mock(serviceClass, Answers.CALLS_REAL_METHODS);
        Method method = serviceClass.getDeclaredMethod("convertToDTO", ConnectionConfig.class);
        method.setAccessible(true);

        ConnectionConfig config = new ConnectionConfig();
        config.setConnectType("SERVICE_NAME");
        config.setOracleLoginRole("SYSDBA");
        // 动态参数留空：避免依赖实例上的 ObjectMapper
        config.setDynamicParams(null);

        ConnectionDTO dto = (ConnectionDTO) method.invoke(service, config);

        assertEquals("SERVICE_NAME", dto.getConnectType());
        assertEquals("SYSDBA", dto.getOracleLoginRole());
    }
}
// @AI-End Rd8Kx 20261009 Claude Code
