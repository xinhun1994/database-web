package com.database.controller;

import com.database.annotation.RequireResourceAccess;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.TableExportRequest;
import com.database.service.DatabaseObjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/object")
@RequiredArgsConstructor
@Slf4j
// @AI-Begin Ba3Ct 20260625 Claude
// 类级资源授权：本控制器各方法首参均为 connectionId，默认要求 READ；写方法另行声明 WRITE
@RequireResourceAccess(permission = "READ")
// @AI-End Ba3Ct 20260625 Claude
public class DatabaseObjectController {
    
    private final DatabaseObjectService objectService;
    
    // 用于异步处理流式响应的线程池
    private final ExecutorService executorService = Executors.newCachedThreadPool();
    
    // 临时文件存储：fileId -> File
    private final Map<String, File> tempFileStorage = new ConcurrentHashMap<>();
    
    // 临时文件目录
    private static final String TEMP_DIR = System.getProperty("java.io.tmpdir") + File.separator + "table-export";
    
    // 对象管理：所有角色都可以
    @GetMapping("/{connectionId}/tables")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getTables(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        try {
            return Result.success(objectService.getTables(connectionId, schema));
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("获取表列表失败: " + e.getMessage());
        }
    }
    
    @GetMapping("/{connectionId}/views")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getViews(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        try {
            return Result.success(objectService.getViews(connectionId, schema));
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("获取视图列表失败: " + e.getMessage());
        }
    }
    
    @GetMapping("/{connectionId}/indexes")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getIndexes(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema,
            @RequestParam(required = false) String tableName) {
        return Result.success(objectService.getIndexes(connectionId, schema, tableName));
    }
    
    @GetMapping("/{connectionId}/synonyms")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getSynonyms(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        return Result.success(objectService.getSynonyms(connectionId, schema));
    }
    
    @GetMapping("/{connectionId}/procedures")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getProcedures(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        return Result.success(objectService.getProcedures(connectionId, schema));
    }
    
    @GetMapping("/{connectionId}/triggers")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getTriggers(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema,
            @RequestParam(required = false) String tableName) {
        return Result.success(objectService.getTriggers(connectionId, schema, tableName));
    }
    
    @GetMapping("/{connectionId}/sequences")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getSequences(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        try {
            return Result.success(objectService.getSequences(connectionId, schema));
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("获取序列列表失败: " + e.getMessage());
        }
    }
    
    @GetMapping("/{connectionId}/table-structure")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Map<String, Object>> getTableStructure(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema,
            @RequestParam String tableName) {
        return Result.success(objectService.getTableStructure(connectionId, schema, tableName));
    }
    
    @PostMapping("/{connectionId}/update-table-structure")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Ba4Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Ba4Ct 20260625 Claude
    public Result<Void> updateTableStructure(@PathVariable Long connectionId,
            @RequestParam(required = false) String schema,
            @Valid @RequestBody com.database.dto.UpdateTableStructureRequest request) {
        try {
            objectService.updateTableStructure(connectionId, schema, request);
            return Result.success(null);
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("更新表结构失败: " + e.getMessage());
        }
    }
    
    @GetMapping("/{connectionId}/ddl")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<String> getDdl(@PathVariable Long connectionId,
            @RequestParam(required = false) String schema,
            @RequestParam String objectType,
            @RequestParam String objectName) {
        return Result.success(objectService.generateDdl(connectionId, schema, objectType, objectName));
    }
    
    @GetMapping("/{connectionId}/schemas")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<String>> getSchemas(@PathVariable Long connectionId) {
        return Result.success(objectService.getSchemas(connectionId));
    }
    
    /**
     * 导出表结构到Excel（流式，使用SSE推送进度）
     */
    @PostMapping(value = "/{connectionId}/export-tables/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public SseEmitter exportTablesStream(@PathVariable Long connectionId,
                                         @Valid @RequestBody TableExportRequest request) {
        log.info("收到表结构导出请求: connectionId={}, tableCount={}", connectionId, request.getTables().size());
        
        // 创建SseEmitter，设置超时时间为10分钟
        SseEmitter emitter = new SseEmitter(600000L);
        
        // 在异步线程中处理导出任务
        executorService.execute(() -> {
            File tempFile = null;
            String fileId = null;
            try {
                // 确保临时目录存在
                Path tempDirPath = Paths.get(TEMP_DIR);
                if (!Files.exists(tempDirPath)) {
                    Files.createDirectories(tempDirPath);
                }
                
                // 创建临时文件
                fileId = UUID.randomUUID().toString();
                String fileName = "table-structure-export-" + fileId + ".xlsx";
                tempFile = new File(TEMP_DIR, fileName);
                tempFileStorage.put(fileId, tempFile);
                
                // 转换请求中的表列表
                List<DatabaseObjectService.TableExportInfo> tables = request.getTables().stream()
                    .map(tableInfo -> new DatabaseObjectService.TableExportInfo(
                        tableInfo.getSchema(),
                        tableInfo.getTableName()
                    ))
                    .collect(Collectors.toList());
                
                // 导出到临时文件
                try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                    objectService.exportTablesToExcelStream(
                        connectionId,
                        tables,
                        fos,
                        (current, total, tableName) -> {
                            try {
                                Map<String, Object> data = new HashMap<>();
                                data.put("type", "progress");
                                data.put("current", current);
                                data.put("total", total);
                                data.put("tableName", tableName);
                                data.put("percentage", (int) ((current * 100.0) / total));
                                
                                emitter.send(SseEmitter.event()
                                    .name("message")
                                    .data(data));
                            } catch (IOException e) {
                                log.error("发送进度信息失败", e);
                            }
                        }
                    );
                }
                
                // 发送完成消息
                Map<String, Object> completeData = new HashMap<>();
                completeData.put("type", "complete");
                completeData.put("fileId", fileId);
                completeData.put("downloadUrl", "/object/download/" + fileId);
                
                emitter.send(SseEmitter.event()
                    .name("message")
                    .data(completeData));
                
                emitter.complete();
                
                log.info("表结构导出完成: connectionId={}, fileId={}, fileSize={}", 
                    connectionId, fileId, tempFile.length());
                
            } catch (Exception e) {
                log.error("导出表结构失败", e);
                try {
                    Map<String, Object> errorData = new HashMap<>();
                    errorData.put("type", "error");
                    errorData.put("message", e.getMessage());
                    
                    emitter.send(SseEmitter.event()
                        .name("error")
                        .data(errorData));
                } catch (IOException ioException) {
                    log.error("发送错误消息失败", ioException);
                }
                emitter.completeWithError(e);
                
                // 清理临时文件
                if (tempFile != null && tempFile.exists()) {
                    tempFile.delete();
                }
                if (fileId != null) {
                    tempFileStorage.remove(fileId);
                }
            }
        });
        
        // 设置超时和完成回调
        emitter.onTimeout(() -> {
            log.warn("表结构导出SSE连接超时: connectionId={}", connectionId);
            emitter.complete();
        });
        
        emitter.onCompletion(() -> {
            log.debug("表结构导出SSE连接完成: connectionId={}", connectionId);
        });
        
        emitter.onError((ex) -> {
            log.error("表结构导出SSE连接错误: connectionId={}", connectionId, ex);
        });
        
        return emitter;
    }
    
    /**
     * 下载导出的Excel文件
     */
    @GetMapping("/download/{fileId}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public void downloadFile(@PathVariable String fileId, HttpServletResponse response) throws IOException {
        File file = tempFileStorage.get(fileId);
        if (file == null || !file.exists()) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.getWriter().write("文件不存在或已过期");
            return;
        }
        
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=" + file.getName());
        response.setContentLengthLong(file.length());
        
        try (FileInputStream fis = new FileInputStream(file);
             BufferedInputStream bis = new BufferedInputStream(fis);
             OutputStream os = response.getOutputStream()) {
            
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = bis.read(buffer)) != -1) {
                os.write(buffer, 0, bytesRead);
            }
            os.flush();
        }
        
        // 下载后删除临时文件
        file.delete();
        tempFileStorage.remove(fileId);
        
        log.info("文件下载完成: fileId={}", fileId);
    }
    
    /**
     * 初始化时创建临时目录
     */
    @javax.annotation.PostConstruct
    public void init() {
        try {
            Path tempDirPath = Paths.get(TEMP_DIR);
            if (!Files.exists(tempDirPath)) {
                Files.createDirectories(tempDirPath);
            }
            log.info("表导出临时目录已创建: {}", TEMP_DIR);
        } catch (IOException e) {
            log.error("创建临时目录失败", e);
        }
    }
}

