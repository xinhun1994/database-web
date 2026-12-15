package com.database.util;

import com.database.enums.DatabaseType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
// @AI-Begin Lo7Dz 20261209 Claude Code
import static org.junit.jupiter.api.Assertions.assertNotNull;
// @AI-End Lo7Dz 20261209 Claude Code
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin T2nW8 20261204 Claude Code
/**
 * RowidSqlSupport 单测：固定「保守注入」契约——只有 Oracle/达梦的单表简单 SELECT 才追加 ROWID，
 * 复杂查询一律返回 null 由调用方保持原 SQL；同时校验结果行 __ROWID__ → ROWID 的键名归一化。
 */
class RowidSqlSupportTest {

    @Test
    @DisplayName("仅 Oracle / 达梦 支持 ROWID 伪列")
    void supportsRowid_onlyForOracleAndDm() {
        assertTrue(RowidSqlSupport.supportsRowid(DatabaseType.ORACLE));
        assertTrue(RowidSqlSupport.supportsRowid(DatabaseType.DM));
        assertFalse(RowidSqlSupport.supportsRowid(DatabaseType.MYSQL));
        assertFalse(RowidSqlSupport.supportsRowid(DatabaseType.GAUSSDB));
        assertFalse(RowidSqlSupport.supportsRowid(DatabaseType.POSTGRESQL));
        assertFalse(RowidSqlSupport.supportsRowid(DatabaseType.REDIS));
        assertFalse(RowidSqlSupport.supportsRowid(DatabaseType.KAFKA));
        assertFalse(RowidSqlSupport.supportsRowid(null));
    }

    @Test
    @DisplayName("SELECT * 注入后把裸 * 改写为表名/别名限定符 .*")
    void injectRowid_starUsesTableOrAliasQualifier() {
        assertEquals("SELECT ROWID AS \"__ROWID__\", emp.* FROM emp",
                RowidSqlSupport.injectRowid("SELECT * FROM emp"));
        assertEquals("SELECT ROWID AS \"__ROWID__\", e.* FROM scott.emp e",
                RowidSqlSupport.injectRowid("SELECT * FROM scott.emp e"));
        assertEquals("SELECT ROWID AS \"__ROWID__\", e.* FROM emp AS e",
                RowidSqlSupport.injectRowid("SELECT * FROM emp AS e"));
        assertEquals("SELECT ROWID AS \"__ROWID__\", emp.* FROM scott.emp",
                RowidSqlSupport.injectRowid("SELECT * FROM scott.emp"));
    }

    @Test
    @DisplayName("显式列清单、ORDER BY、t.* 与双引号标识符均可注入")
    void injectRowid_explicitColumnsAndQuotedIdentifiers() {
        assertEquals("SELECT ROWID AS \"__ROWID__\", empno, ename FROM emp WHERE deptno = 10",
                RowidSqlSupport.injectRowid("SELECT empno, ename FROM emp WHERE deptno = 10"));
        assertEquals("SELECT ROWID AS \"__ROWID__\", id FROM t ORDER BY id",
                RowidSqlSupport.injectRowid("SELECT id FROM t ORDER BY id"));
        assertEquals("SELECT ROWID AS \"__ROWID__\", t.* FROM emp t",
                RowidSqlSupport.injectRowid("SELECT t.* FROM emp t"));
        assertEquals("SELECT ROWID AS \"__ROWID__\", \"EMP\".* FROM \"EMP\"",
                RowidSqlSupport.injectRowid("SELECT * FROM \"EMP\""));
        assertEquals("SELECT ROWID AS \"__ROWID__\", e.* FROM \"SCOTT\".\"EMP\" e",
                RowidSqlSupport.injectRowid("SELECT * FROM \"SCOTT\".\"EMP\" e"));
    }

    @Test
    @DisplayName("字符串字面量中的 FROM/JOIN 不影响判定，正常单表查询仍可注入")
    void injectRowid_ignoresKeywordsInsideStringLiterals() {
        assertEquals("SELECT ROWID AS \"__ROWID__\", id, 'FROM JOIN' AS note FROM t",
                RowidSqlSupport.injectRowid("SELECT id, 'FROM JOIN' AS note FROM t"));
        assertEquals("SELECT ROWID AS \"__ROWID__\", id FROM t WHERE name = 'a FROM b JOIN c'",
                RowidSqlSupport.injectRowid("SELECT id FROM t WHERE name = 'a FROM b JOIN c'"));
    }

    @Test
    @DisplayName("CTE / DISTINCT / JOIN / 多表 / 派生表 / 聚合 / 集合运算均放弃注入")
    void injectRowid_returnsNullForComplexQueries() {
        assertNull(RowidSqlSupport.injectRowid("WITH x AS (SELECT 1 FROM dual) SELECT * FROM x"));
        assertNull(RowidSqlSupport.injectRowid("SELECT DISTINCT * FROM emp"));
        assertNull(RowidSqlSupport.injectRowid("SELECT a.id FROM a JOIN b ON a.id = b.id"));
        assertNull(RowidSqlSupport.injectRowid("SELECT * FROM a, b"));
        assertNull(RowidSqlSupport.injectRowid("SELECT * FROM (SELECT 1 FROM dual) t"));
        assertNull(RowidSqlSupport.injectRowid("SELECT deptno, COUNT(*) FROM emp GROUP BY deptno"));
        assertNull(RowidSqlSupport.injectRowid("SELECT id FROM a UNION SELECT id FROM b"));
        assertNull(RowidSqlSupport.injectRowid("SELECT id FROM a MINUS SELECT id FROM b"));
        assertNull(RowidSqlSupport.injectRowid("SELECT id FROM a INTERSECT SELECT id FROM b"));
        assertNull(RowidSqlSupport.injectRowid("SELECT * FROM emp HAVING COUNT(*) > 1"));
        assertNull(RowidSqlSupport.injectRowid("SELECT * FROM emp START WITH mgr IS NULL"));
        assertNull(RowidSqlSupport.injectRowid("SELECT * FROM emp CONNECT BY PRIOR empno = mgr"));
        assertNull(RowidSqlSupport.injectRowid("SELECT * FROM emp MODEL DIMENSION BY (empno)"));
    }

    @Test
    @DisplayName("已带 ROWID、缺少 FROM、非 SELECT 开头均不注入")
    void injectRowid_returnsNullForUnsupportedShapes() {
        assertNull(RowidSqlSupport.injectRowid("SELECT rowid, id FROM t"));
        assertNull(RowidSqlSupport.injectRowid("SELECT t.rowid, t.id FROM t"));
        assertNull(RowidSqlSupport.injectRowid("SELECT 1"));
        assertNull(RowidSqlSupport.injectRowid("(SELECT * FROM emp)"));
        assertNull(RowidSqlSupport.injectRowid("UPDATE emp SET ename = 'x'"));
        assertNull(RowidSqlSupport.injectRowid(""));
        assertNull(RowidSqlSupport.injectRowid(null));
    }

    @Test
    @DisplayName("normalizeRowidKeys 将 __ROWID__ 原位改名为 ROWID，其它键与无别名行不受影响")
    void normalizeRowidKeys_renamesInPlace() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("__ROWID__", "AAAABBBB");
        row.put("ID", 1);
        row.put("NAME", "x");

        Map<String, Object> noRowid = new LinkedHashMap<>();
        noRowid.put("ID", 2);

        List<Map<String, Object>> records = new ArrayList<>(Arrays.asList(row, noRowid));
        RowidSqlSupport.normalizeRowidKeys(records);

        assertFalse(row.containsKey("__ROWID__"));
        assertEquals("AAAABBBB", row.get("ROWID"));
        assertEquals(1, row.get("ID"));
        assertEquals("x", row.get("NAME"));
        assertEquals(Arrays.asList("ROWID", "ID", "NAME"), new ArrayList<>(row.keySet()));
        // 无别名键的行保持原样，不新增 ROWID
        assertEquals(Collections.singleton("ID"), noRowid.keySet());
        assertFalse(noRowid.containsKey("ROWID"));
    }

    @Test
    @DisplayName("normalizeRowidKeys 对 null / 空集合安全")
    void normalizeRowidKeys_handlesNullAndEmpty() {
        RowidSqlSupport.normalizeRowidKeys(null);
        RowidSqlSupport.normalizeRowidKeys(Collections.emptyList());
    }

    // @AI-Begin Mp8Ea 20261209 Claude Code
    @Test
    @DisplayName("plan 带出注入后的 SQL 与解析出的 schema/表名，且 SQL 与 injectRowid 逐字符一致")
    void plan_exposesParsedTableReference() {
        RowidSqlSupport.InjectionPlan unqualified = RowidSqlSupport.plan("SELECT * FROM emp");
        assertNotNull(unqualified);
        assertNull(unqualified.getSchema());
        assertEquals("emp", unqualified.getTable());
        assertEquals(RowidSqlSupport.injectRowid("SELECT * FROM emp"), unqualified.getSql());

        RowidSqlSupport.InjectionPlan qualified = RowidSqlSupport.plan("SELECT * FROM scott.emp e");
        assertNotNull(qualified);
        assertEquals("scott", qualified.getSchema());
        assertEquals("emp", qualified.getTable());
        assertEquals(RowidSqlSupport.injectRowid("SELECT * FROM scott.emp e"), qualified.getSql());

        // 双引号标识符要给出已去引号的 schema/表名，便于直接查元数据
        RowidSqlSupport.InjectionPlan quoted = RowidSqlSupport.plan("SELECT * FROM \"SCOTT\".\"EMP\"");
        assertNotNull(quoted);
        assertEquals("SCOTT", quoted.getSchema());
        assertEquals("EMP", quoted.getTable());
        assertEquals(RowidSqlSupport.injectRowid("SELECT * FROM \"SCOTT\".\"EMP\""), quoted.getSql());
    }

    @Test
    @DisplayName("plan 对不可安全注入的查询返回 null")
    void plan_returnsNullForUnsupportedShapes() {
        assertNull(RowidSqlSupport.plan("SELECT a.id FROM a JOIN b ON a.id=b.id"));
        assertNull(RowidSqlSupport.plan("SELECT DISTINCT * FROM emp"));
        assertNull(RowidSqlSupport.plan(null));
    }
    // @AI-End Mp8Ea 20261209 Claude Code
}
// @AI-End T2nW8 20261204 Claude Code
