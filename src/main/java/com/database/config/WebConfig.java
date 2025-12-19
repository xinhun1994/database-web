package com.database.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Bean
    public CorsFilter corsFilter() {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowCredentials(true);
        config.addAllowedOriginPattern("*");
        config.addAllowedHeader("*");
        config.addAllowedMethod("*");
        source.registerCorsConfiguration("/**", config);
        return new CorsFilter(source);
    }

    @Override
    public void addResourceHandlers(@NonNull ResourceHandlerRegistry registry) {
        // 配置静态资源映射
        // 前端构建后的文件在 classpath:/static/static/ 目录下
        // 当请求 /static/js/main.fe2e9542.js 时：
        //   - 匹配模式 /static/** 会匹配 /static/js/main.fe2e9542.js
        //   - 剩余部分是 js/main.fe2e9542.js（不包含 /static/）
        //   - 所以需要在资源位置后面加上 /static/，查找 classpath:/static/static/js/main.fe2e9542.js
        registry.addResourceHandler("/static/**")
                .addResourceLocations("classpath:/static/static/")
                .setCachePeriod(3600);

        // Monaco Editor 静态资源（用于离线部署）
        // 前端构建产物会包含 /monaco/vs/**，必须作为静态文件直接返回，不能被转发到 index.html
        registry.addResourceHandler("/monaco/**")
                .addResourceLocations("classpath:/static/monaco/")
                .setCachePeriod(3600);
        
        // 处理根目录下的其他静态资源文件（如果存在）
        registry.addResourceHandler("/*.js", "/*.css", "/*.ico", "/*.png", "/*.jpg", "/*.svg", 
                "/*.woff", "/*.woff2", "/*.ttf", "/*.eot", "/asset-manifest.json", "/manifest.json")
                .addResourceLocations("classpath:/static/")
                .setCachePeriod(3600);
        
        // 处理 index.html
        registry.addResourceHandler("/index.html")
                .addResourceLocations("classpath:/static/index.html");
    }

    @Override
    public void addViewControllers(@NonNull ViewControllerRegistry registry) {
        // 配置前端路由，根路径返回 index.html（用于SPA应用）
        registry.addViewController("/").setViewName("forward:/index.html");
    }
}

