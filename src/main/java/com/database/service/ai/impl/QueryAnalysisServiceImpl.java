package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.QueryAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 查询结果分析服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class QueryAnalysisServiceImpl implements QueryAnalysisService {
    
    private final List<LLMProvider> llmProviders;
    
    @Value("${ai.default-provider:doubao}")
    private String defaultProvider;
    
    @Value("${ai.query-analysis.max-sample-rows:1000}")
    private Integer maxSampleRows;
    
    @Override
    public QueryAnalysisResponse analyzeQueryResult(QueryAnalysisRequest request) {
        QueryAnalysisRequest.ResultData resultData = request.getResultData();
        if (resultData == null || resultData.getRows() == null || resultData.getRows().isEmpty()) {
            throw new RuntimeException("查询结果数据不能为空");
        }
        
        QueryAnalysisResponse response = new QueryAnalysisResponse();
        
        List<String> analysisTypes = request.getAnalysisTypes();
        if (analysisTypes == null || analysisTypes.isEmpty()) {
            analysisTypes = Arrays.asList("STATISTICS", "ANOMALY_DETECTION", "VISUALIZATION", "INSIGHTS");
        }
        
        // 采样数据（如果数据量太大）
        List<List<Object>> sampleRows = resultData.getRows();
        if (sampleRows.size() > maxSampleRows) {
            sampleRows = sampleRows.subList(0, maxSampleRows);
        }
        
        // 1. 统计信息
        if (analysisTypes.contains("STATISTICS")) {
            QueryAnalysisResponse.Statistics statistics = calculateStatistics(resultData.getColumns(), sampleRows);
            response.setStatistics(statistics);
        }
        
        // 2. 异常检测
        if (analysisTypes.contains("ANOMALY_DETECTION")) {
            List<QueryAnalysisResponse.Anomaly> anomalies = detectAnomalies(resultData.getColumns(), sampleRows);
            response.setAnomalies(anomalies);
        }
        
        // 3. 可视化建议
        if (analysisTypes.contains("VISUALIZATION")) {
            List<QueryAnalysisResponse.VisualizationSuggestion> visualizations = suggestVisualizations(
                resultData.getColumns(), sampleRows, response.getStatistics());
            response.setVisualizationSuggestions(visualizations);
        }
        
        // 4. 数据洞察（使用AI）
        if (analysisTypes.contains("INSIGHTS")) {
            List<String> insights = generateInsights(request.getSql(), resultData, response);
            response.setInsights(insights);
        }
        
        return response;
    }
    
    /**
     * 计算统计信息
     */
    private QueryAnalysisResponse.Statistics calculateStatistics(List<String> columns, List<List<Object>> rows) {
        QueryAnalysisResponse.Statistics statistics = new QueryAnalysisResponse.Statistics();
        statistics.setTotalRows(rows.size());
        statistics.setNumericColumns(new HashMap<>());
        statistics.setCategoricalColumns(new HashMap<>());
        
        if (columns == null || columns.isEmpty() || rows.isEmpty()) {
            return statistics;
        }
        
        // 分析每一列
        for (int colIndex = 0; colIndex < columns.size(); colIndex++) {
            final int finalColIndex = colIndex;
            String columnName = columns.get(colIndex);
            List<Object> columnValues = rows.stream()
                .map(row -> finalColIndex < row.size() ? row.get(finalColIndex) : null)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
            
            if (columnValues.isEmpty()) {
                continue;
            }
            
            // 判断是否为数值类型
            if (isNumericColumn(columnValues)) {
                QueryAnalysisResponse.Statistics.NumericColumnStats numericStats = calculateNumericStats(columnValues);
                statistics.getNumericColumns().put(columnName, numericStats);
            } else {
                QueryAnalysisResponse.Statistics.CategoricalColumnStats categoricalStats = calculateCategoricalStats(columnValues);
                statistics.getCategoricalColumns().put(columnName, categoricalStats);
            }
        }
        
        return statistics;
    }
    
    /**
     * 判断是否为数值列
     */
    private boolean isNumericColumn(List<Object> values) {
        int numericCount = 0;
        int sampleSize = Math.min(10, values.size());
        
        for (int i = 0; i < sampleSize; i++) {
            Object value = values.get(i);
            if (value instanceof Number) {
                numericCount++;
            } else if (value instanceof String) {
                try {
                    Double.parseDouble(value.toString());
                    numericCount++;
                } catch (NumberFormatException e) {
                    // 不是数字
                }
            }
        }
        
        return numericCount * 2 >= sampleSize; // 至少50%是数字
    }
    
    /**
     * 计算数值列统计
     */
    private QueryAnalysisResponse.Statistics.NumericColumnStats calculateNumericStats(List<Object> values) {
        List<Double> numbers = values.stream()
            .map(v -> {
                if (v instanceof Number) {
                    return ((Number) v).doubleValue();
                } else if (v instanceof String) {
                    try {
                        return Double.parseDouble(v.toString());
                    } catch (NumberFormatException e) {
                        return null;
                    }
                }
                return null;
            })
            .filter(Objects::nonNull)
            .collect(Collectors.toList());
        
        if (numbers.isEmpty()) {
            return new QueryAnalysisResponse.Statistics.NumericColumnStats();
        }
        
        Collections.sort(numbers);
        
        QueryAnalysisResponse.Statistics.NumericColumnStats stats = new QueryAnalysisResponse.Statistics.NumericColumnStats();
        stats.setMin(numbers.get(0));
        stats.setMax(numbers.get(numbers.size() - 1));
        
        // 计算平均值
        double sum = numbers.stream().mapToDouble(Double::doubleValue).sum();
        stats.setMean(sum / numbers.size());
        
        // 计算中位数
        int mid = numbers.size() / 2;
        if (numbers.size() % 2 == 0) {
            stats.setMedian((numbers.get(mid - 1) + numbers.get(mid)) / 2.0);
        } else {
            stats.setMedian(numbers.get(mid));
        }
        
        // 计算标准差
        double mean = stats.getMean();
        double variance = numbers.stream()
            .mapToDouble(n -> Math.pow(n - mean, 2))
            .average()
            .orElse(0.0);
        stats.setStdDev(Math.sqrt(variance));
        
        return stats;
    }
    
    /**
     * 计算分类列统计
     */
    private QueryAnalysisResponse.Statistics.CategoricalColumnStats calculateCategoricalStats(List<Object> values) {
        Map<Object, Integer> valueCounts = new HashMap<>();
        for (Object value : values) {
            valueCounts.put(value, valueCounts.getOrDefault(value, 0) + 1);
        }
        
        QueryAnalysisResponse.Statistics.CategoricalColumnStats stats = new QueryAnalysisResponse.Statistics.CategoricalColumnStats();
        stats.setUniqueCount(valueCounts.size());
        
        // 获取Top值
        List<QueryAnalysisResponse.Statistics.CategoricalColumnStats.TopValue> topValues = valueCounts.entrySet().stream()
            .sorted(Map.Entry.<Object, Integer>comparingByValue().reversed())
            .limit(5)
            .map(entry -> {
                QueryAnalysisResponse.Statistics.CategoricalColumnStats.TopValue topValue = 
                    new QueryAnalysisResponse.Statistics.CategoricalColumnStats.TopValue();
                topValue.setValue(entry.getKey());
                topValue.setCount(entry.getValue());
                return topValue;
            })
            .collect(Collectors.toList());
        
        stats.setTopValues(topValues);
        return stats;
    }
    
    /**
     * 异常检测
     */
    private List<QueryAnalysisResponse.Anomaly> detectAnomalies(List<String> columns, List<List<Object>> rows) {
        List<QueryAnalysisResponse.Anomaly> anomalies = new ArrayList<>();
        
        if (columns == null || columns.isEmpty() || rows.isEmpty()) {
            return anomalies;
        }
        
        // 检测每一列的异常
        for (int colIndex = 0; colIndex < columns.size(); colIndex++) {
            final int finalColIndex = colIndex;
            String columnName = columns.get(colIndex);
            List<Object> columnValues = rows.stream()
                .map(row -> finalColIndex < row.size() ? row.get(finalColIndex) : null)
                .collect(Collectors.toList());
            
            // 检测缺失值
            for (int i = 0; i < columnValues.size(); i++) {
                if (columnValues.get(i) == null) {
                    QueryAnalysisResponse.Anomaly anomaly = new QueryAnalysisResponse.Anomaly();
                    anomaly.setType("MISSING");
                    anomaly.setColumn(columnName);
                    anomaly.setRowIndex(i);
                    anomaly.setValue(null);
                    anomaly.setDescription("发现空值");
                    anomalies.add(anomaly);
                }
            }
            
            // 检测数值异常值（如果列是数值类型）
            if (isNumericColumn(columnValues.stream().filter(Objects::nonNull).collect(Collectors.toList()))) {
                List<Double> numbers = columnValues.stream()
                    .filter(Objects::nonNull)
                    .map(v -> {
                        if (v instanceof Number) {
                            return ((Number) v).doubleValue();
                        } else if (v instanceof String) {
                            try {
                                return Double.parseDouble(v.toString());
                            } catch (NumberFormatException e) {
                                return null;
                            }
                        }
                        return null;
                    })
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
                
                if (numbers.size() > 10) {
                    Collections.sort(numbers);
                    double q1 = numbers.get(numbers.size() / 4);
                    double q3 = numbers.get(numbers.size() * 3 / 4);
                    double iqr = q3 - q1;
                    double lowerBound = q1 - 1.5 * iqr;
                    double upperBound = q3 + 1.5 * iqr;
                    
                    for (int i = 0; i < columnValues.size(); i++) {
                        Object value = columnValues.get(i);
                        if (value != null) {
                            double numValue;
                            try {
                                if (value instanceof Number) {
                                    numValue = ((Number) value).doubleValue();
                                } else {
                                    numValue = Double.parseDouble(value.toString());
                                }
                                
                                if (numValue < lowerBound || numValue > upperBound) {
                                    QueryAnalysisResponse.Anomaly anomaly = new QueryAnalysisResponse.Anomaly();
                                    anomaly.setType("OUTLIER");
                                    anomaly.setColumn(columnName);
                                    anomaly.setRowIndex(i);
                                    anomaly.setValue(value);
                                    anomaly.setDescription(String.format("异常值，超出正常范围 [%.2f, %.2f]", lowerBound, upperBound));
                                    anomalies.add(anomaly);
                                }
                            } catch (NumberFormatException e) {
                                // 忽略
                            }
                        }
                    }
                }
            }
        }
        
        // 检测重复行
        Map<String, List<Integer>> rowMap = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            String rowKey = rows.get(i).toString();
            rowMap.computeIfAbsent(rowKey, k -> new ArrayList<>()).add(i);
        }
        
        for (Map.Entry<String, List<Integer>> entry : rowMap.entrySet()) {
            if (entry.getValue().size() > 1) {
                QueryAnalysisResponse.Anomaly anomaly = new QueryAnalysisResponse.Anomaly();
                anomaly.setType("DUPLICATE");
                anomaly.setColumn("所有列");
                anomaly.setRowIndex(entry.getValue().get(0));
                anomaly.setValue(entry.getKey());
                anomaly.setDescription("发现重复行，共" + entry.getValue().size() + "行");
                anomalies.add(anomaly);
            }
        }
        
        return anomalies;
    }
    
    /**
     * 可视化建议
     */
    private List<QueryAnalysisResponse.VisualizationSuggestion> suggestVisualizations(
            List<String> columns, List<List<Object>> rows, QueryAnalysisResponse.Statistics statistics) {
        List<QueryAnalysisResponse.VisualizationSuggestion> suggestions = new ArrayList<>();
        
        if (columns == null || columns.isEmpty() || statistics == null) {
            return suggestions;
        }
        
        // 如果有时间列和数值列，建议折线图
        boolean hasTimeColumn = columns.stream().anyMatch(col -> 
            col.toLowerCase().contains("time") || col.toLowerCase().contains("date") || 
            col.toLowerCase().contains("日期") || col.toLowerCase().contains("时间"));
        
        if (hasTimeColumn && !statistics.getNumericColumns().isEmpty()) {
            String timeCol = columns.stream()
                .filter(col -> col.toLowerCase().contains("time") || col.toLowerCase().contains("date") || 
                              col.toLowerCase().contains("日期") || col.toLowerCase().contains("时间"))
                .findFirst()
                .orElse(columns.get(0));
            
            String numericCol = statistics.getNumericColumns().keySet().iterator().next();
            
            QueryAnalysisResponse.VisualizationSuggestion suggestion = new QueryAnalysisResponse.VisualizationSuggestion();
            suggestion.setType("LINE_CHART");
            suggestion.setTitle("趋势分析");
            suggestion.setDescription("建议使用折线图展示" + numericCol + "随时间的变化趋势");
            suggestion.setXAxis(timeCol);
            suggestion.setYAxis(numericCol);
            suggestions.add(suggestion);
        }
        
        // 如果有分类列，建议饼图或柱状图
        if (!statistics.getCategoricalColumns().isEmpty()) {
            String categoricalCol = statistics.getCategoricalColumns().keySet().iterator().next();
            QueryAnalysisResponse.Statistics.CategoricalColumnStats catStats = 
                statistics.getCategoricalColumns().get(categoricalCol);
            
            if (catStats.getUniqueCount() <= 10) {
                QueryAnalysisResponse.VisualizationSuggestion suggestion = new QueryAnalysisResponse.VisualizationSuggestion();
                suggestion.setType("PIE_CHART");
                suggestion.setTitle("分布分析");
                suggestion.setDescription("建议使用饼图展示" + categoricalCol + "的分布情况");
                suggestion.setCategory(categoricalCol);
                suggestions.add(suggestion);
            } else {
                QueryAnalysisResponse.VisualizationSuggestion suggestion = new QueryAnalysisResponse.VisualizationSuggestion();
                suggestion.setType("BAR_CHART");
                suggestion.setTitle("分布分析");
                suggestion.setDescription("建议使用柱状图展示" + categoricalCol + "的分布情况");
                suggestion.setXAxis(categoricalCol);
                suggestions.add(suggestion);
            }
        }
        
        // 如果有两个数值列，建议散点图
        if (statistics.getNumericColumns().size() >= 2) {
            List<String> numericCols = new ArrayList<>(statistics.getNumericColumns().keySet());
            QueryAnalysisResponse.VisualizationSuggestion suggestion = new QueryAnalysisResponse.VisualizationSuggestion();
            suggestion.setType("SCATTER_PLOT");
            suggestion.setTitle("相关性分析");
            suggestion.setDescription("建议使用散点图分析" + numericCols.get(0) + "和" + numericCols.get(1) + "的相关性");
            suggestion.setXAxis(numericCols.get(0));
            suggestion.setYAxis(numericCols.get(1));
            suggestions.add(suggestion);
        }
        
        return suggestions;
    }
    
    /**
     * 生成数据洞察（使用AI）
     */
    private List<String> generateInsights(String sql, QueryAnalysisRequest.ResultData resultData, QueryAnalysisResponse response) {
        try {
            LLMProvider provider = getLLMProvider();
            if (provider == null || !provider.isAvailable()) {
                log.warn("LLM Provider不可用，跳过AI洞察生成");
                return Collections.emptyList();
            }
            
            // 构建提示词
            StringBuilder prompt = new StringBuilder();
            prompt.append("你是一个数据分析专家。请分析以下查询结果，提供数据洞察。\n\n");
            prompt.append("SQL查询: ").append(sql).append("\n\n");
            prompt.append("结果行数: ").append(resultData.getRowCount()).append("\n\n");
            
            if (response.getStatistics() != null) {
                prompt.append("统计信息:\n");
                if (response.getStatistics().getNumericColumns() != null) {
                    response.getStatistics().getNumericColumns().forEach((col, stats) -> {
                        prompt.append("- ").append(col).append(": 平均值=").append(stats.getMean())
                              .append(", 最小值=").append(stats.getMin())
                              .append(", 最大值=").append(stats.getMax()).append("\n");
                    });
                }
                if (response.getStatistics().getCategoricalColumns() != null) {
                    response.getStatistics().getCategoricalColumns().forEach((col, stats) -> {
                        prompt.append("- ").append(col).append(": 唯一值数量=").append(stats.getUniqueCount()).append("\n");
                    });
                }
                prompt.append("\n");
            }
            
            if (response.getAnomalies() != null && !response.getAnomalies().isEmpty()) {
                prompt.append("发现的异常:\n");
                response.getAnomalies().stream().limit(5).forEach(anomaly -> {
                    prompt.append("- ").append(anomaly.getDescription()).append("\n");
                });
                prompt.append("\n");
            }
            
            prompt.append("请提供3-5条数据洞察，每条洞察应该简洁明了，重点关注数据中的模式、趋势或异常。");
            
            // 调用LLM
            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(Arrays.asList(
                new Message("system", "你是一个数据分析专家，擅长从数据中发现洞察和模式。"),
                new Message("user", prompt.toString())
            ));
            
            LLMResponse llmResponse = provider.chat(llmRequest);
            String content = llmResponse.getContent();
            
            // 解析洞察（按行分割）
            List<String> insights = Arrays.stream(content.split("\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty() && (s.startsWith("-") || s.matches("^\\d+\\.")))
                .map(s -> s.replaceFirst("^[-\\d+\\.]\\s*", ""))
                .filter(s -> s.length() > 10) // 过滤太短的
                .limit(5)
                .collect(Collectors.toList());
            
            if (insights.isEmpty()) {
                // 如果解析失败，直接使用原始内容
                insights = Arrays.asList(content.split("\n"))
                    .stream()
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .limit(5)
                    .collect(Collectors.toList());
            }
            
            return insights;
            
        } catch (Exception e) {
            log.error("生成数据洞察失败", e);
            return Collections.emptyList();
        }
    }
    
    /**
     * 获取LLM Provider
     */
    private LLMProvider getLLMProvider() {
        return llmProviders.stream()
            .filter(p -> p.getName().equals(defaultProvider) && p.isAvailable())
            .findFirst()
            .orElse(null);
    }
}

