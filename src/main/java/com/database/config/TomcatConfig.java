package com.database.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.Connector;
import org.apache.coyote.AbstractProtocol;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Tomcat配置类
 * 用于配置Tomcat的socket超时时间，解决大数据响应时的超时问题
 */
@Configuration
@Slf4j
public class TomcatConfig {
    
    /**
     * 自定义Tomcat配置，增加socket写入超时时间
     */
    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> tomcatCustomizer() {
        return factory -> {
            factory.addConnectorCustomizers(connector -> {
                configureSocketProperties(connector);
            });
        };
    }

    private void configureSocketProperties(Connector connector) {
        try {
            final Object handler = connector.getProtocolHandler();
            if (handler instanceof AbstractProtocol) {
                AbstractProtocol<?> protocol = (AbstractProtocol<?>) handler;
                protocol.setConnectionTimeout(300000);
            } else {
                log.warn("当前ProtocolHandler不支持连接超时设置: {}", handler.getClass().getName());
            }

            // 直接通过Connector属性设置Socket相关参数
            connector.setProperty("socket.soTimeout", "300000");
            connector.setProperty("socket.tcpNoDelay", "true");
            connector.setProperty("socket.rxBufSize", "65536");
            connector.setProperty("socket.txBufSize", "65536");

            log.info("Tomcat Socket配置: soTimeout=300000ms, tcpNoDelay=true, bufferSize=65536");
        } catch (Exception ex) {
            log.warn("配置Tomcat Socket属性失败，将使用默认值", ex);
        }
    }
}

