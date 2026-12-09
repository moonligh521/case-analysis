# 案情分析

把案情材料走完解析、争议焦点、法条匹配和报告，并让人在关键步骤确认。

本仓库是 [moonligh](https://moonligh.cn/) 的个人开源项目，采用 [Apache-2.0](LICENSE) 许可证。

## 概述

一份卷宗里可以同时有 PDF、Word 和图片。本项目把分析分成四个阶段：材料解析、争议焦点、法条匹配、报告生成。每个阶段都可以确认、修订或回滚。

解析同时使用本地文本提取和视觉 OCR。分块采用语义边界和跨页重叠窗口，并保留页码与块坐标，报告里的事实句能回到原文。法条检索分成两路：向量检索负责语义相近的表述，BM25 负责法条原文里的术语；两路合并去重，再经 Rerank 进入生成。检索条件来自案情和争议焦点。

风险提示和证据链放在独立线程池里并行生成，并用版本号避免旧结果覆盖新结果。生成之后核对事实有没有原文、主体有没有混淆、引用的法条是否存在，有缺陷就回到对应阶段重试。示例案情使用虚构或公开文本。

## 状态

版本 **1.0.0**，与 `report-interpreter`、`moonligh-platform` 对齐：JDK 21、Spring Boot 4.1.1、`platform-bom` 1.0.0。

业务代码在 `case-analysis-api` 与 `case-analysis-service`。运行底座（契约、执行、工具、质量、评测、治理）在 `moonligh-platform` 的 `platform-runtime-*`，版本同为 1.0.0。模型、OCR、向量、Redis、MQ 使用已有的 platform 模块，不在本仓再写一套。文书起草、合同审核和数字分身不在本仓。

## 功能范围

- 按材料解析、争议焦点、法条匹配、报告生成四段推进，并支持确认、修订和回滚
- 用本地文本提取和视觉 OCR 解析 PDF、Word 和图片
- 语义分块保留页码和块坐标，跨页使用重叠窗口
- 围绕案情和争议焦点做向量检索与 BM25 检索，合并去重后再 Rerank
- 用独立线程池并行生成风险提示和证据链，并用版本号避免旧结果覆盖新结果
- 核对事实出处、主体是否混淆、法条是否存在，有缺陷则回到对应阶段重试

## 技术选择

五个仓库使用同一套运行时。本仓版本 **1.0.0**，依赖 `platform-bom` **1.0.0**，模型接入使用 Spring AI。

- JDK 21
- Spring Boot 4.1.1
- Spring AI 2.0.1
- MySQL 8.0.46
- Redis 8.2.10
- RocketMQ 5.5.1，Java 客户端使用 rocketmq-spring 2.3.6（版本由 `platform-bom` 管理）

在本仓库中，Spring AI 负责分阶段生成、检索后的上下文和引用核对。MySQL 按版本保存阶段结果和报告。Redis 保存进行中的确认状态。风险提示和证据链在独立线程池里并行生成。

构建从仓库根目录执行 `mvn -B verify`。查询语句放在 `case-analysis-service` 的 `src/main/resources/mapper`。MySQL 表结构在 `case-analysis-service/src/main/resources/db/mysql/schema.sql`，只含结构，不含数据。

## 目录

```text
case-analysis-api/        对外契约
case-analysis-service/    控制器、用例、领域、基础设施、启动入口
```

Java 包名是 `com.moonligh.caseanalysis`。运行底座包名是 `com.moonligh.consult.framework.runtime`，放在 `moonligh-platform`。

## 数据

示例卷宗使用虚构情节或可公开引用的文本。客户卷宗、代理材料和未公开文书不进入仓库。

## 路线图

- [ ] 按材料解析、争议焦点、法条匹配、报告生成四段推进，并支持确认、修订和回滚
- [ ] 用本地文本提取和视觉 OCR 解析 PDF、Word 和图片
- [ ] 语义分块保留页码和块坐标，跨页使用重叠窗口
- [ ] 围绕案情和争议焦点做向量检索与 BM25 检索，合并去重后再 Rerank
- [ ] 用独立线程池并行生成风险提示和证据链，并用版本号避免旧结果覆盖新结果
- [ ] 核对事实出处、主体是否混淆、法条是否存在，有缺陷则回到对应阶段重试
- [ ] 补齐构建文件、启动入口和示例
- [ ] 为核心路径补测试

## 声明

本项目提供的是案情材料整理，不能替代律师意见或正式法律服务。

## 系列仓库

- `registration-assistant`：导诊挂号助手
- `report-interpreter`：报告解读
- `nutritionist`：饮食方案
- `contract-review`：合同审查

## 参与贡献

贡献方式见 [CONTRIBUTING.md](CONTRIBUTING.md)，行为准则见 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)。安全问题见 [SECURITY.md](SECURITY.md)，请不要把漏洞细节写进公开 Issue。

## 许可证

Copyright 2026 moonligh

本项目使用 Apache License 2.0，全文见 [LICENSE](LICENSE)。
