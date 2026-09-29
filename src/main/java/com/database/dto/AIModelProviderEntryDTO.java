package com.database.dto;

import com.database.enums.AIModelProviderType;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 单个 Provider 条目（页面可编辑）：在通用连接参数之上补充标识、显示名与协议方言。
 *
 * <p>继承 {@link AIModelProviderConfigDTO} 以复用全部字段校验约束，避免重复声明。
 */
// @AI-Begin t2Rv8 20260929 Claude Code
@Data
@EqualsAndHashCode(callSuper = true)
public class AIModelProviderEntryDTO extends AIModelProviderConfigDTO {

    /** 条目唯一标识；留空由服务端生成。旧配置迁移时沿用 deepseek / doubao */
    private String id;

    /** 显示名称；留空按方言取默认名 */
    private String name;

    /** 协议方言；留空视为通用 */
    private AIModelProviderType type;
}
// @AI-End t2Rv8 20260929 Claude Code
