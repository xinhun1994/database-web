package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.ExplainNode;
import com.database.dto.ExplainTree;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ConnectionService;
import com.database.service.ExplainService;
import com.database.util.ConnectionManager;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
// @AI-Begin Ea2Im 20260626 Claude
import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.LLMProviderResolver;
import com.database.service.ai.SchemaService;
import com.database.exception.AiServiceException;
import java.util.Arrays;
// @AI-End Ea2Im 20260626 Claude
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// @AI-Begin Ep8Im 20260625 Claude
import java.util.regex.Matcher;
import java.util.regex.Pattern;
// @AI-End Ep8Im 20260625 Claude

// @AI-Begin Ep4Im 20260625 Claude
/**
 * {@link ExplainService} 实现：按 DatabaseType 分发原生 EXPLAIN，解析为 {@link ExplainTree}。
 * 当前覆盖 MySQL（FORMAT=JSON）与 Oracle（PLAN_TABLE）；其余库型明确报错而非静默。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ExplainServiceImpl implements ExplainService {

    private final ConnectionConfigRepository connectionRepository;
    private final ConnectionService connectionService;
    private final ConnectionManager connectionManager;
    private final ObjectMapper objectMapper = new ObjectMapper();
    // @AI-Begin Ea3Im 20260626 Claude
    private final LLMProviderResolver llmProviderResolver;
    private final SchemaService schemaService;
    // @AI-End Ea3Im 20260626 Claude

    @Override
    public ExplainTree explain(Long connectionId, String sql) {
        ConnectionConfig config = connectionRepository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        String cleanSql = stripTrailingSemicolon(sql);
        try {
            switch (dbType) {
                case MYSQL:
                    return parseMySqlJson(runSingleValueExplain(config, dbType,
                            "EXPLAIN FORMAT=JSON " + cleanSql));
                case ORACLE:
                    return parseOraclePlan(runOraclePlan(config, dbType, cleanSql));
                // @AI-Begin Ep6Im 20260625 Claude
                case DM:
                    return explainDm(config, dbType, cleanSql);
                // @AI-End Ep6Im 20260625 Claude
                // @AI-Begin Eg1Im 20260625 Claude
                case GAUSSDB:
                    return parseGaussJson(runConcatExplain(config, dbType,
                            "EXPLAIN (FORMAT JSON) " + cleanSql));
                // @AI-End Eg1Im 20260625 Claude
                // @AI-Begin Pg9Ep 20260721 Claude
                case POSTGRESQL: {
                    // PostgreSQL 与 GaussDB 同为 Postgres 系，EXPLAIN (FORMAT JSON) 输出结构一致，复用同一解析路径
                    ExplainTree pgTree = parseGaussJson(runConcatExplain(config, dbType,
                            "EXPLAIN (FORMAT JSON) " + cleanSql));
                    // parseGaussJson 默认将 databaseType 标记为 GAUSSDB，此处修正为真实的 POSTGRESQL
                    pgTree.setDatabaseType(DatabaseType.POSTGRESQL.name());
                    return pgTree;
                }
                // @AI-End Pg9Ep 20260721 Claude
                default:
                    throw new UnsupportedOperationException("暂不支持该数据库的执行计划：" + dbType);
            }
        } catch (UnsupportedOperationException e) {
            throw e;
        } catch (Exception e) {
            log.error("获取执行计划失败: connectionId={}", connectionId, e);
            throw new RuntimeException("获取执行计划失败: " + e.getMessage());
        }
    }

    // @AI-Begin Ea4Im 20260626 Claude
    @Override
    public String analyze(Long connectionId, String sql) {
        ExplainTree tree = explain(connectionId, sql);
        LLMProvider provider = llmProviderResolver.getAvailableProvider();
        if (provider == null || !provider.isAvailable()) {
            throw AiServiceException.badRequest("AI 模型不可用，无法解读执行计划，请检查 AI 配置");
        }
        String rawPlan = tree.getRaw() != null && !tree.getRaw().isEmpty()
                ? tree.getRaw() : summarizeTree(tree.getRoot(), 0, new StringBuilder()).toString();

        StringBuilder prompt = new StringBuilder();
        prompt.append("你是资深数据库性能优化专家。请解读以下原生执行计划，给出：\n");
        prompt.append("1) 计划逐层含义（用通俗语言）；2) 性能瓶颈（如全表/全索引扫描、高代价节点、排序/聚合开销）；");
        prompt.append("3) 可执行的优化建议（索引、改写、统计信息等）。请用简洁 Markdown 输出。\n\n");
        prompt.append("数据库类型: ").append(tree.getDatabaseType()).append("\n\n");
        prompt.append("SQL:\n").append(sql).append("\n\n");
        prompt.append("执行计划(原生):\n").append(rawPlan).append("\n");
        try {
            String schemaPrompt = schemaService.getSchemaPrompt(connectionId);
            if (schemaPrompt != null && !schemaPrompt.isEmpty()) {
                prompt.append("\n相关 Schema:\n").append(schemaPrompt).append("\n");
            }
        } catch (Exception e) {
            log.debug("获取 Schema 失败，跳过: {}", e.getMessage());
        }

        LLMRequest req = new LLMRequest();
        req.setMessages(Arrays.asList(
                new Message("system", "你是资深数据库性能优化专家，擅长解读执行计划并给出优化建议。"),
                new Message("user", prompt.toString())));
        // @AI-Begin Ex1mT 20260814 Claude
        // 解读提示词较长（含 Schema），且默认推理模型（如 deepseek-v4-flash）会先产出思考内容再给结论；
        // 调大 maxTokens，避免结论被截断或 content 为空
        req.setMaxTokens(8192);
        // @AI-End Ex1mT 20260814 Claude
        LLMResponse resp = provider.chat(req);
        return resp != null ? resp.getContent() : null;
    }

    /**
     * 无原生计划文本时，将计划树扁平化为缩进文本供 AI 解读。
     */
    private StringBuilder summarizeTree(ExplainNode node, int depth, StringBuilder sb) {
        if (node == null) {
            return sb;
        }
        for (int i = 0; i < depth; i++) {
            sb.append("  ");
        }
        sb.append(node.getOperation());
        if (node.getObjectName() != null) {
            sb.append(" ").append(node.getObjectName());
        }
        if (node.getCost() != null) {
            sb.append(" [cost=").append(node.getCost());
            if (node.getEstimatedRows() != null) {
                sb.append(", rows=").append(node.getEstimatedRows());
            }
            sb.append("]");
        }
        if (node.getExtra() != null) {
            sb.append(" ; ").append(node.getExtra());
        }
        sb.append("\n");
        for (ExplainNode c : node.getChildren()) {
            summarizeTree(c, depth + 1, sb);
        }
        return sb;
    }
    // @AI-End Ea4Im 20260626 Claude

    /**
     * 执行返回单个字符串值的 EXPLAIN（MySQL JSON）。
     */
    private String runSingleValueExplain(ConnectionConfig config, DatabaseType dbType, String explainSql)
            throws Exception {
        Connection conn = openConnection(config, dbType);
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType);
             ResultSet rs = stmt.executeQuery(explainSql)) {
            return rs.next() ? rs.getString(1) : "{}";
        }
    }

    /**
     * Oracle：EXPLAIN PLAN FOR + 查 PLAN_TABLE，返回计划行。
     */
    private List<Map<String, Object>> runOraclePlan(ConnectionConfig config, DatabaseType dbType, String sql)
            throws Exception {
        Connection conn = openConnection(config, dbType);
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType)) {
            stmt.execute("EXPLAIN PLAN FOR " + sql);
        }
        String planSql = "SELECT id, parent_id, operation, options, object_name, cardinality, cost "
                + "FROM plan_table ORDER BY id";
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType);
             ResultSet rs = stmt.executeQuery(planSql)) {
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= cols; i++) {
                    row.put(meta.getColumnLabel(i).toUpperCase(), rs.getObject(i));
                }
                rows.add(row);
            }
        }
        return rows;
    }

    private Connection openConnection(ConnectionConfig config, DatabaseType dbType) throws Exception {
        ConnectionDTO dto = connectionService.convertEntityToDto(config);
        return connectionManager.getConnection(config.getId(), dto, dbType);
    }

    // @AI-Begin Ep7Im 20260625 Claude
    /**
     * 达梦执行计划：优先 Oracle 兼容的 EXPLAIN PLAN FOR + PLAN_TABLE，失败/空再退回文本 EXPLAIN。
     */
    private ExplainTree explainDm(ConnectionConfig config, DatabaseType dbType, String sql) {
        // 策略一：Oracle 兼容 PLAN_TABLE
        try {
            List<Map<String, Object>> rows = runOraclePlan(config, dbType, sql);
            if (rows != null && !rows.isEmpty()) {
                ExplainTree t = parseOraclePlan(rows);
                t.setDatabaseType(DatabaseType.DM.name());
                log.info("达梦执行计划取自 PLAN_TABLE，节点数={}", rows.size());
                return t;
            }
            log.warn("达梦 PLAN_TABLE 无数据，回退文本 EXPLAIN");
        } catch (Exception e) {
            log.warn("达梦 PLAN_TABLE 方式不可用（{}），回退文本 EXPLAIN", e.getMessage());
        }
        // 策略二：文本 EXPLAIN
        try {
            return parseDmPlan(runDmExplainLines(config, dbType, sql));
        } catch (Exception e) {
            throw new RuntimeException("获取达梦执行计划失败: " + e.getMessage());
        }
    }

    /**
     * 达梦 EXPLAIN：返回文本计划行（每行一个算子，含缩进层级）。
     * 兼容不同驱动行为：用 execute()+getMoreResults 遍历所有结果集，读取每行全部列，
     * 单元格内含换行再拆分；避免仅读首列/首结果集导致漏取。
     */
    private List<String> runDmExplainLines(ConnectionConfig config, DatabaseType dbType, String sql)
            throws Exception {
        Connection conn = openConnection(config, dbType);
        List<String> lines = new ArrayList<>();
        // 达梦 DmdbStatement 通过 getExplain() 暴露计划：执行后立即读取该缓冲。
        try (Statement stmt = conn.createStatement()) {
            // 优先：EXPLAIN <sql>（仅规划不真正取数），随后 getExplain()
            stmt.execute("EXPLAIN " + sql);
            String plan = invokeDmGetExplain(stmt);
            // 兜底：个别版本需执行原始语句后再取计划；仅对只读 SELECT/WITH 放行，避免误执行写操作
            if (isBlank(plan) && isReadOnlySql(sql)) {
                stmt.execute(sql);
                plan = invokeDmGetExplain(stmt);
            }
            addSplitLines(lines, plan);
            if (lines.isEmpty()) {
                log.warn("达梦 getExplain() 未返回计划文本，SQL={}", sql);
            } else {
                log.info("达梦 getExplain() 采集到 {} 行计划文本", lines.size());
            }
        }
        return lines;
    }

    /**
     * 解析达梦 EXPLAIN 文本计划为执行计划树（按 '#' 前缩进判定层级，栈式建树，可单测）。
     * 行样例：{@code 2     #PRJT2: [1, 96, 0]; exp_num(2)} —— 去掉行首 id 后，'#' 前空格数表示深度。
     */
    protected ExplainTree parseDmPlan(List<String> lines) {
        ExplainTree tree = new ExplainTree();
        tree.setDatabaseType(DatabaseType.DM.name());
        if (lines != null) {
            tree.setRaw(String.join("\n", lines));
        }
        ExplainNode root = null;
        Double rootCost = null;
        // 栈元素：[indent, node]
        java.util.Deque<Object[]> stack = new java.util.ArrayDeque<>();
        if (lines != null) {
            for (String line : lines) {
                int hashIdx = line.indexOf('#');
                if (hashIdx < 0) {
                    continue;
                }
                String afterId = line.replaceFirst("^\\s*\\d+", "");
                int indent = countLeadingSpaces(afterId);
                ExplainNode node = buildDmNode(afterId.trim());

                while (!stack.isEmpty() && (Integer) stack.peek()[0] >= indent) {
                    stack.pop();
                }
                if (stack.isEmpty()) {
                    if (root == null) {
                        root = node;
                        rootCost = node.getCost();
                    }
                } else {
                    ((ExplainNode) stack.peek()[1]).addChild(node);
                }
                stack.push(new Object[]{indent, node});
            }
        }
        // @AI-Begin Ep9Im 20260625 Claude
        // 兜底：若未解析出 '#' 算子节点但有原文，按行构建扁平树，保证计划可见
        if (root == null && lines != null && !lines.isEmpty()) {
            root = new ExplainNode();
            root.setOperation("PLAN");
            for (String line : lines) {
                ExplainNode child = new ExplainNode();
                child.setOperation(line.trim());
                root.addChild(child);
            }
        }
        // @AI-End Ep9Im 20260625 Claude
        final double total = rootCost != null ? rootCost : 0d;
        applyCostPercent(root, total);
        tree.setRoot(root);
        tree.setTotalCost(total);
        return tree;
    }

    /**
     * 由 "#OP: [cost, card, ...]; extra" 文本构造节点。
     */
    private ExplainNode buildDmNode(String body) {
        ExplainNode n = new ExplainNode();
        String op = body.startsWith("#") ? body.substring(1) : body;
        int colon = op.indexOf(':');
        n.setOperation((colon >= 0 ? op.substring(0, colon) : op).trim());

        Matcher m = Pattern.compile("\\[([^\\]]*)\\]").matcher(body);
        if (m.find()) {
            String[] parts = m.group(1).split(",");
            if (parts.length >= 1) {
                n.setCost(parseDoubleSafe(parts[0]));
            }
            if (parts.length >= 2) {
                Long rows = parseLongSafe(parts[1]);
                n.setEstimatedRows(rows);
            }
        }
        int semi = body.indexOf(';');
        if (semi >= 0 && semi + 1 < body.length()) {
            n.setExtra(body.substring(semi + 1).trim());
        }
        return n;
    }

    private void applyCostPercent(ExplainNode node, double total) {
        if (node == null) {
            return;
        }
        if (node.getCost() != null && total > 0) {
            node.setCostPercent(round(node.getCost() / total * 100d));
        }
        for (ExplainNode c : node.getChildren()) {
            applyCostPercent(c, total);
        }
    }

    /**
     * 反射调用达梦 DmdbStatement 的 getExplain() 取计划文本（解包代理）。
     */
    private String invokeDmGetExplain(Statement stmt) {
        Object real = stmt;
        try {
            real = stmt.unwrap(Statement.class);
        } catch (Exception ignore) {
            // 非包装类型，直接用原对象
        }
        try {
            java.lang.reflect.Method m = real.getClass().getMethod("getExplain");
            Object v = m.invoke(real);
            return v == null ? null : String.valueOf(v);
        } catch (Exception e) {
            log.warn("达梦 getExplain() 调用失败: {}", e.getMessage());
            return null;
        }
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private boolean isReadOnlySql(String sql) {
        if (sql == null) {
            return false;
        }
        String s = sql.trim().toUpperCase();
        return s.startsWith("SELECT") || s.startsWith("WITH");
    }

    /**
     * 将含换行的文本按行拆分追加到结果（跳过空行）。
     */
    private void addSplitLines(List<String> lines, String text) {
        if (text == null) {
            return;
        }
        for (String line : text.split("\\r?\\n")) {
            if (!line.trim().isEmpty()) {
                lines.add(line);
            }
        }
    }

    private int countLeadingSpaces(String s) {
        int i = 0;
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) {
            i++;
        }
        return i;
    }

    private Double parseDoubleSafe(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private Long parseLongSafe(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return null;
        }
    }
    // @AI-End Ep7Im 20260625 Claude

    // @AI-Begin Eg2Im 20260625 Claude
    /**
     * 执行返回多行文本的 EXPLAIN 并拼接（GaussDB/PostgreSQL 的 FORMAT JSON 计划文本）。
     */
    private String runConcatExplain(ConnectionConfig config, DatabaseType dbType, String explainSql)
            throws Exception {
        Connection conn = openConnection(config, dbType);
        StringBuilder sb = new StringBuilder();
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType);
             ResultSet rs = stmt.executeQuery(explainSql)) {
            while (rs.next()) {
                String v = rs.getString(1);
                if (v != null) {
                    sb.append(v);
                }
            }
        }
        return sb.length() == 0 ? "[]" : sb.toString();
    }

    /**
     * 解析 GaussDB/PostgreSQL EXPLAIN (FORMAT JSON) 输出为执行计划树（可单测）。
     */
    protected ExplainTree parseGaussJson(String json) throws Exception {
        ExplainTree tree = new ExplainTree();
        tree.setDatabaseType(DatabaseType.GAUSSDB.name());
        tree.setRaw(json);
        JsonNode arr = objectMapper.readTree(json);
        JsonNode planNode = arr.isArray() && arr.size() > 0 ? arr.get(0).path("Plan") : arr.path("Plan");
        double total = planNode.path("Total Cost").asDouble(0d);
        tree.setTotalCost(total);
        tree.setRoot(buildGaussNode(planNode, total));
        return tree;
    }

    private ExplainNode buildGaussNode(JsonNode plan, double total) {
        ExplainNode n = new ExplainNode();
        n.setOperation(plan.path("Node Type").asText("节点"));
        if (plan.has("Relation Name")) {
            n.setObjectName(plan.path("Relation Name").asText(null));
        } else if (plan.has("Index Name")) {
            n.setObjectName(plan.path("Index Name").asText(null));
        }
        if (plan.has("Plan Rows")) {
            n.setEstimatedRows(plan.path("Plan Rows").asLong());
        }
        if (plan.has("Total Cost")) {
            double cost = plan.path("Total Cost").asDouble();
            n.setCost(cost);
            n.setCostPercent(total > 0 ? round(cost / total * 100d) : null);
        }
        String extra = plan.has("Filter") ? plan.path("Filter").asText()
                : (plan.has("Index Cond") ? plan.path("Index Cond").asText() : null);
        n.setExtra(extra);
        JsonNode children = plan.path("Plans");
        if (children.isArray()) {
            for (JsonNode child : children) {
                n.addChild(buildGaussNode(child, total));
            }
        }
        return n;
    }
    // @AI-End Eg2Im 20260625 Claude

    /**
     * 解析 MySQL EXPLAIN FORMAT=JSON 输出为执行计划树（可单测）。
     */
    protected ExplainTree parseMySqlJson(String json) throws Exception {
        ExplainTree tree = new ExplainTree();
        tree.setDatabaseType(DatabaseType.MYSQL.name());
        tree.setRaw(json);
        JsonNode root = objectMapper.readTree(json);
        JsonNode qb = root.path("query_block");
        double total = qb.path("cost_info").path("query_cost").asDouble(0d);
        tree.setTotalCost(total);

        ExplainNode rootNode = new ExplainNode();
        rootNode.setOperation("query_block");
        rootNode.setCost(total);
        rootNode.setCostPercent(total > 0 ? 100d : null);
        collectMySqlTableNodes(qb, rootNode, total);
        tree.setRoot(rootNode);
        return tree;
    }

    /**
     * 递归收集所有含 table_name 的节点，挂到父节点下。
     */
    private void collectMySqlTableNodes(JsonNode node, ExplainNode parent, double total) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            if (node.has("table_name")) {
                ExplainNode child = buildMySqlTableNode(node, total);
                parent.addChild(child);
                // 表节点内部可能还有子查询，继续向下收集到该表节点
                node.fields().forEachRemaining(e -> collectMySqlTableNodes(e.getValue(), child, total));
                return;
            }
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                collectMySqlTableNodes(fields.next().getValue(), parent, total);
            }
        } else if (node.isArray()) {
            for (JsonNode el : node) {
                collectMySqlTableNodes(el, parent, total);
            }
        }
    }

    private ExplainNode buildMySqlTableNode(JsonNode table, double total) {
        ExplainNode n = new ExplainNode();
        n.setOperation("table");
        n.setObjectName(table.path("table_name").asText(null));
        n.setAccessType(table.path("access_type").asText(null));
        if (table.has("rows_examined_per_scan")) {
            n.setEstimatedRows(table.path("rows_examined_per_scan").asLong());
        }
        JsonNode costInfo = table.path("cost_info");
        double cost = costInfo.path("read_cost").asDouble(0d) + costInfo.path("eval_cost").asDouble(0d);
        if (cost == 0d) {
            cost = costInfo.path("prefix_cost").asDouble(0d);
        }
        n.setCost(cost);
        n.setCostPercent(total > 0 ? round(cost / total * 100d) : null);
        if (table.has("attached_condition")) {
            n.setExtra(table.path("attached_condition").asText());
        }
        return n;
    }

    /**
     * 解析 Oracle PLAN_TABLE 行为执行计划树（按 parent_id 链接，可单测）。
     */
    protected ExplainTree parseOraclePlan(List<Map<String, Object>> rows) {
        ExplainTree tree = new ExplainTree();
        tree.setDatabaseType(DatabaseType.ORACLE.name());
        Map<Long, ExplainNode> idToNode = new HashMap<>();
        ExplainNode root = null;
        double total = 0d;
        for (Map<String, Object> row : rows) {
            Long id = toLong(row.get("ID"));
            ExplainNode node = new ExplainNode();
            String op = str(row.get("OPERATION"));
            String options = str(row.get("OPTIONS"));
            node.setOperation(options == null || options.isEmpty() ? op : op + " (" + options + ")");
            node.setObjectName(str(row.get("OBJECT_NAME")));
            node.setEstimatedRows(toLong(row.get("CARDINALITY")));
            Double cost = toDouble(row.get("COST"));
            node.setCost(cost);
            if (id != null) {
                idToNode.put(id, node);
            }
            Long parentId = toLong(row.get("PARENT_ID"));
            if (parentId == null) {
                root = node;
                total = cost != null ? cost : 0d;
            }
        }
        // 链接父子并计算占比
        final double totalCost = total;
        for (Map<String, Object> row : rows) {
            Long id = toLong(row.get("ID"));
            Long parentId = toLong(row.get("PARENT_ID"));
            ExplainNode node = idToNode.get(id);
            if (node != null && node.getCost() != null) {
                node.setCostPercent(totalCost > 0 ? round(node.getCost() / totalCost * 100d) : null);
            }
            if (parentId != null && idToNode.containsKey(parentId)) {
                idToNode.get(parentId).addChild(node);
            }
        }
        tree.setRoot(root);
        tree.setTotalCost(total);
        return tree;
    }

    private double round(double v) {
        return Math.round(v * 100d) / 100d;
    }

    private Long toLong(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : null;
    }

    private Double toDouble(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : null;
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private String stripTrailingSemicolon(String sql) {
        if (sql == null) {
            return "";
        }
        String s = sql.trim();
        return s.endsWith(";") ? s.substring(0, s.length() - 1).trim() : s;
    }
}
// @AI-End Ep4Im 20260625 Claude
