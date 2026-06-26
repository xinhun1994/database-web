package com.database.service;

import com.database.model.SqlSnippet;

import java.util.List;
import java.util.Map;

// @AI-Begin Sn3Sv 20260625 Claude
/**
 * SQL 收藏/片段服务：CRUD、按 owner/shared 查询、参数渲染。
 */
public interface SqlSnippetService {

    SqlSnippet create(SqlSnippet snippet);

    SqlSnippet update(Long id, SqlSnippet snippet);

    void delete(Long id);

    /** 我的收藏（仅本人）。 */
    List<SqlSnippet> listMine();

    /** 可见收藏：本人 + 他人共享。 */
    List<SqlSnippet> listAccessible();

    /**
     * 渲染参数：仅替换片段已声明的占位（:name），避免注入。
     */
    String render(Long id, Map<String, Object> paramValues);
}
// @AI-End Sn3Sv 20260625 Claude
