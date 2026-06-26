package com.database.service.impl;

import com.database.common.PageResult;
import com.database.model.AuditLog;
import com.database.repository.AuditLogRepository;
import com.database.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.persistence.criteria.Predicate;
import javax.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// @AI-Begin Au5Im 20260625 Claude
/**
 * {@link AuditService} 实现：从安全上下文与方法入参解析审计要素并持久化、检索。
 * 审计失败绝不影响主流程。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditServiceImpl implements AuditService {

    private static final int MAX_DETAIL_LEN = 2000;

    private final AuditLogRepository repository;

    @Override
    public void save(String action, Object[] args, Object result, boolean success, String errorMsg) {
        try {
            AuditLog log = new AuditLog();
            log.setAction(action);
            String username = currentUsername();
            if (username == null) {
                // 登录等场景 SecurityContext 尚无用户，回退取入参用户名
                username = extractString(args, "getUsername");
            }
            log.setUsername(username);
            log.setIp(currentIp());
            log.setConnectionId(extractLong(args, "getConnectionId"));
            log.setTarget(truncate(extractString(args, "getTableName", "getName"), 256));
            log.setDetail(truncate(buildDetail(args, errorMsg), MAX_DETAIL_LEN));
            log.setRowsAffected(extractRows(result));
            log.setSuccess(success);
            repository.save(log);
        } catch (Exception e) {
            AuditServiceImpl.log.warn("写审计日志失败（已忽略，不影响主流程）: {}", e.getMessage());
        }
    }

    @Override
    public PageResult<AuditLog> search(String username, String action, Long connectionId,
                                       LocalDateTime start, LocalDateTime end, int current, int size) {
        Pageable pageable = PageRequest.of(Math.max(current - 1, 0), size,
                Sort.by(Sort.Direction.DESC, "createTime"));
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (username != null && !username.trim().isEmpty()) {
                ps.add(cb.equal(root.get("username"), username.trim()));
            }
            if (action != null && !action.trim().isEmpty()) {
                ps.add(cb.equal(root.get("action"), action.trim()));
            }
            if (connectionId != null) {
                ps.add(cb.equal(root.get("connectionId"), connectionId));
            }
            if (start != null) {
                ps.add(cb.greaterThanOrEqualTo(root.get("createTime"), start));
            }
            if (end != null) {
                ps.add(cb.lessThanOrEqualTo(root.get("createTime"), end));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
        Page<AuditLog> page = repository.findAll(spec, pageable);
        return new PageResult<>(page.getContent(), page.getTotalElements(), current, size);
    }

    private String buildDetail(Object[] args, String errorMsg) {
        // 仅记录安全字段，绝不 toString 任意 DTO（避免泄露密码等敏感字段）
        StringBuilder sb = new StringBuilder();
        // @AI-Begin Rq9Xx 20260626 Claude
        String sql = extractString(args, "getSql");
        if (sql != null) {
            sb.append("sql=").append(sql);
        }
        String key = extractString(args, "getKey");
        if (key != null) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append("key=").append(key);
        }
        String fileName = extractString(args, "getFileName");
        if (fileName != null) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append("file=").append(fileName);
        }
        // @AI-End Rq9Xx 20260626 Claude
        if (errorMsg != null && !errorMsg.trim().isEmpty()) {
            if (sb.length() > 0) {
                sb.append(" | ");
            }
            sb.append("error=").append(errorMsg);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private Long extractRows(Object result) {
        if (result == null) {
            return null;
        }
        Object value = result;
        Object data = invokeGetter(result, "getData");
        if (data != null) {
            value = data;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return null;
    }

    private Long extractLong(Object[] args, String getter) {
        Object v = firstNonNull(args, getter);
        if (v instanceof Number) {
            return ((Number) v).longValue();
        }
        // 回退：路径参数型端点（如删除连接）直接传 Long 作为连接 ID
        if (args != null) {
            for (Object arg : args) {
                if (arg instanceof Long) {
                    return (Long) arg;
                }
            }
        }
        return null;
    }

    private String extractString(Object[] args, String... getters) {
        for (String getter : getters) {
            Object v = firstNonNull(args, getter);
            if (v != null) {
                return String.valueOf(v);
            }
        }
        return null;
    }

    private Object firstNonNull(Object[] args, String getter) {
        if (args == null) {
            return null;
        }
        for (Object arg : args) {
            Object v = invokeGetter(arg, getter);
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private Object invokeGetter(Object target, String getter) {
        if (target == null) {
            return null;
        }
        try {
            Method m = target.getClass().getMethod(getter);
            return m.invoke(target);
        } catch (Exception e) {
            return null;
        }
    }

    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        // @AI-Begin Au8Im 20260625 Claude
        // 匿名（如登录时尚未鉴权）视为无用户，便于回退取入参用户名
        if (auth == null || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        return auth.getName();
        // @AI-End Au8Im 20260625 Claude
    }

    private String currentIp() {
        try {
            ServletRequestAttributes attrs =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs == null) {
                return null;
            }
            HttpServletRequest req = attrs.getRequest();
            String xff = req.getHeader("X-Forwarded-For");
            if (xff != null && !xff.trim().isEmpty()) {
                return xff.split(",")[0].trim();
            }
            return req.getRemoteAddr();
        } catch (Exception e) {
            return null;
        }
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
// @AI-End Au5Im 20260625 Claude
