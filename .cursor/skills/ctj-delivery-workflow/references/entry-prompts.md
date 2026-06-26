# ctj-delivery-workflow 入口提示词

使用前约定：

- 若项目已有 `AGENTS.md`、`CLAUDE.md` 或等价规则文件，文档目录、门禁和收尾标准优先遵循项目约定
- 下列路径占位符请按当前项目替换，不要机械照抄

## 1. 需求仍需澄清

```text
使用 ctj-delivery-workflow。
读取现有需求材料，继续 ce-brainstorm，更新原文档，不要新建重复文档。
阶段结束后按固定模板给出下一步提示。
```

## 2. 从需求进入设计

```text
使用 ctj-delivery-workflow。
读取 <需求文档路径>，执行 ce-plan。
设计文档输出到项目约定目录，阶段结束后按固定模板给出下一步提示。
```

## 3. 从设计进入开发

```text
使用 ctj-delivery-workflow。
#taskID:<纯数字> / #bugID:<纯数字>
读取 <设计文档路径>，执行 ce-work。
进入 ce-work 前核对工作项 ID；缺少有效 taskID/bugID 时停止实施并提示用户补充。
严格使用 test-driven-development。
阶段结束后按固定模板给出下一步提示。
```

## 4. 进入联调与测试

```text
使用 ctj-delivery-workflow。
#taskID:<纯数字> / #bugID:<纯数字>
基于当前实现结果先完成联调，再执行测试。
关键业务流补 Playwright，必要时更新项目约定的测试文档。
阶段结束后按固定模板给出下一步提示。
```

## 5. 进入评审

```text
使用 ctj-delivery-workflow。
#taskID:<纯数字> / #bugID:<纯数字>
执行 ce-code-review。
先输出问题、修复方案和影响评估；未经确认不要直接改代码。
若确认需要修改代码并返回 ce-work，必须重新核对当前 #taskID:<纯数字> / #bugID:<纯数字>；缺少有效工作项时只保留评审结论，不得实施修复。
阶段结束后按固定模板给出下一步提示。
```

## 6. 收尾并准备 PR

```text
使用 ctj-delivery-workflow。
#taskID:<纯数字> / #bugID:<纯数字>
回显当前 DevOps工作项。
先执行 finishing-a-development-branch。
进入提交准备前，核对 scrum -e 是否来自当前 taskID/bugID。
缺少 -h 或 -s，或 -h 不大于 0、-s 不在 0 到 100 范围内时，停止提交并提示用户补充合法参数；禁止自动使用默认值。
补齐 -h/-s 后，回显完整 git commit -m "<message>" 并等待确认。
git commit 成功后，git push 单独确认。
阶段结束后按固定模板给出下一步提示。
```

## 7. 任务恢复

```text
使用 ctj-delivery-workflow。
当前属于任务恢复入口，不作为最终任务类型。
先用 ce-sessions 恢复任务上下文，再判断真实任务类型以及当前应从哪个阶段继续。
阶段结束后按固定模板给出下一步提示。
```

## 8. 代码重构

```text
使用 ctj-delivery-workflow。
本次任务类型是代码重构，不是新需求。
先做上下文恢复，再做代码分析，明确当前功能基线、影响范围、受影响模块和回归范围。
中大型重构、跨模块重构、公共契约变化或影响面较大的重构，优先使用 Understand-Anything 做结构理解和影响面分析；
如果是极小范围、低风险、方案明确的局部调整，可降级为常规代码分析；
如果是多模块、高风险、公共契约变化或影响面较大的重构，先 ce-plan。
进入文件修改前，先输出重构确认单并等待用户确认，并核对 #taskID:<纯数字>；缺少有效 taskID 时停止实施并提示用户补充。
阶段结束后按固定模板给出下一步提示。
```

## 9. 历史需求增量 + Understand-Anything 分析

```text
使用 ctj-delivery-workflow。
本次任务类型是历史需求增量。
先做上下文恢复，并结合 Understand-Anything 做代码分析，明确现有实现、影响范围、受影响页面/接口/服务/测试，以及当前是信息充分还是仍需补方案。
如果信息充分且方案明确，先核对 #taskID:<纯数字>，有效后进入 ce-work；
如果信息不足或方案不清，进入 ce-plan；
如果分析后确认本质是缺陷或回归问题，说明切换原因，改为提示 #bugID:<纯数字> 并进入 ce-debug。
阶段结束后按固定模板给出下一步提示。
```

## 10. 无明确需求，先发现机会点

```text
使用 ctj-delivery-workflow。
当前还没有明确需求，先执行 ce-ideate，发现高价值改进点并收敛候选方向。
选定方向后进入 ce-brainstorm；阶段结束后按固定模板给出下一步提示。
```

## 11. bug 修复

```text
使用 ctj-delivery-workflow。
本次任务类型是 bug 修复。
先做上下文恢复，必要时结合代码分析明确异常链路、根因范围和影响模块。
根因不明、链路复杂、反复修复失败、涉及多模块/权限/状态流转/接口联动时，优先使用 Understand-Anything 做代码分析；
如果根因不明、方案不清或影响面不清，进入 ce-debug；
如果根因明确、方案明确且影响面清楚，先核对 #bugID:<纯数字>，有效后进入 ce-work。
阶段结束后按固定模板给出下一步提示。
```

## 12. 交付后沉淀或刷新经验

```text
使用 ctj-delivery-workflow。
#taskID:<纯数字> / #bugID:<纯数字>
本次任务已完成交付，进入经验沉淀阶段。
如果是新解决的问题或可复用经验，执行 ce-compound；
如果已有 docs/solutions/ 内容因重构、迁移、依赖升级或代码变化而过期，执行 ce-compound-refresh。
阶段结束后按固定模板给出下一步提示。
```
