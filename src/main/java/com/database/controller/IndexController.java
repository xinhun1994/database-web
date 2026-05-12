package com.database.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 前端路由控制器
 * 用于处理SPA应用的路由，所有非API请求都返回index.html
 * 
 * 注意：静态资源处理器会优先匹配静态资源文件（JS、CSS、图片等），
 * 对于非静态资源的路径（如 /user），此控制器会返回 index.html，
 * 让 React Router 处理前端路由
 */
@Controller
public class IndexController {

    /**
     * 处理所有非API请求，返回前端页面
     * 这样React Router可以正确处理前端路由
     * 
     * 匹配所有路径，但排除：
     * - /api/** (API请求，由其他Controller处理)
     * - /h2-console/** (H2控制台)
     * - 静态资源文件 (由WebConfig的ResourceHandler优先处理)
     */
    @RequestMapping(value = {
        "/",
        "/login",
        "/connection",
        "/connections",
        "/query",
        "/query-history",
        "/history",
        "/user",
        "/users",
        "/explorer",
        "/batch-execution",
        "/ai-chat",
        "/redis",
        // @AI-Begin k8mN2 20260512 @@Qoder
        "/kafka",
        // @AI-End p4qR7 20260512 @@Qoder
        "/settings",
        "/statistics-query"
    })
    public String index() {
        return "forward:/index.html";
    }
}

