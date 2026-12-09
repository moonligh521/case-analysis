-- 案情分析 MySQL 表结构。来自测试库 legal_admin 的现行结构，不含数据。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `legal_ai_evaluation_run` (
  `evaluation_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '被评测的业务 Run，可空',
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `capability_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `stage_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `document_type_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '标签，不是整数 checkpoint',
  `release_bundle_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `suite_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `case_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `scorecard_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `score_json` json DEFAULT NULL COMMENT '旁路评分，不参与当前发布',
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`evaluation_id`),
  KEY `idx_ai_eval_run` (`run_id`),
  KEY `idx_ai_eval_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`),
  KEY `idx_ai_eval_suite` (`suite_code`,`case_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 旁路评测 Run';

CREATE TABLE IF NOT EXISTS `legal_ai_execution_artifact` (
  `artifact_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `artifact_type` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '领域工件类型码',
  `classification` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'INTERNAL/EXTERNAL/RESTRICTED',
  `object_ref` varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '对象存储引用，不含原文',
  `content_hash` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '内容规范化 hash',
  `schema_version` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `producer_run_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`artifact_id`),
  KEY `idx_ai_exec_artifact_run` (`run_id`),
  KEY `idx_ai_exec_artifact_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`),
  KEY `idx_ai_exec_artifact_hash` (`content_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 不可变工件收据';

CREATE TABLE IF NOT EXISTS `legal_ai_execution_run` (
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '平台 Run 主键',
  `trace_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '一次业务动作的追踪 ID',
  `parent_run_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '父 Run，嵌套执行时填写',
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant' COMMENT '租户',
  `owner_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '所有者',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'CASE_ANALYSIS/DRAFT/AVATAR/CONTRACT_REVIEW',
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '领域聚合 ID，如 sessionId/taskId',
  `stage_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '领域稳定阶段码，如 ANALYSIS_P05/DRAFT_S4',
  `release_bundle_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '启动时冻结的发布包',
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'QUEUED/RUNNING/SUCCEEDED/FAILED/SUPERSEDED',
  `deadline_at` datetime(3) DEFAULT NULL COMMENT '绝对截止时间',
  `started_at` datetime(3) DEFAULT NULL,
  `finished_at` datetime(3) DEFAULT NULL,
  `attempt_no` int NOT NULL DEFAULT '1',
  `error_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `error_message` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `metrics_json` json DEFAULT NULL COMMENT '耗时/token 等非正文指标',
  `idempotency_key` varchar(191) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '租户+聚合类型内幂等',
  `observation_status` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '平台观测可用性，失败不得回灌领域',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`run_id`),
  UNIQUE KEY `uk_ai_exec_run_idem` (`tenant_id`,`aggregate_type`,`idempotency_key`),
  KEY `idx_ai_exec_run_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`),
  KEY `idx_ai_exec_run_trace` (`trace_id`),
  KEY `idx_ai_exec_run_bundle` (`release_bundle_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 唯一运行事实';

CREATE TABLE IF NOT EXISTS `legal_ai_execution_span` (
  `span_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `parent_span_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `stage_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '观测 Span，不是业务步骤',
  `sequence_no` int NOT NULL DEFAULT '0',
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `provider` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `model` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `attempt_no` int NOT NULL DEFAULT '1',
  `cache_hit` tinyint(1) NOT NULL DEFAULT '0',
  `input_digest` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `output_digest` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `error_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `started_at` datetime(3) NOT NULL,
  `finished_at` datetime(3) DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`span_id`),
  KEY `idx_ai_exec_span_run` (`run_id`,`sequence_no`),
  KEY `idx_ai_exec_span_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 内部观测 Span';

CREATE TABLE IF NOT EXISTS `legal_ai_prompt_manifest` (
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '一次 Run 一份冻结清单',
  `manifest_hash` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `release_bundle_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `component_versions_json` json DEFAULT NULL COMMENT 'prompt/model/tool/schema/rule/template/plugin 版本引用',
  `schema_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `tool_policy_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`run_id`),
  KEY `idx_ai_manifest_hash` (`manifest_hash`),
  KEY `idx_ai_manifest_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 运行配置冻结清单';

CREATE TABLE IF NOT EXISTS `legal_ai_quality_finding` (
  `finding_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `rule_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `rule_version` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `severity` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'PASS/WARN/BLOCK/NOT_EVALUATED',
  `evidence_ref` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `repair_target` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `detail_json` json DEFAULT NULL COMMENT '结构化证据，不含正文原文',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`finding_id`),
  KEY `idx_ai_quality_run` (`run_id`),
  KEY `idx_ai_quality_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 质量收据，不含评测分';

CREATE TABLE IF NOT EXISTS `legal_ai_release_approval` (
  `approval_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `bundle_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `decision` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `reviewer` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `reason` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `report_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`approval_id`),
  KEY `idx_ai_approval_bundle` (`bundle_id`,`create_dt`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 发布审批留痕';

CREATE TABLE IF NOT EXISTS `legal_ai_release_bundle` (
  `bundle_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '可按能力而非单次聚合发布',
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `capability_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `bundle_hash` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `version` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'DRAFT/REVIEWING/APPROVED/CANARY/PUBLISHED/REJECTED/ROLLED_BACK/RETIRED/SUSPENDED',
  `components_json` json DEFAULT NULL COMMENT '版本引用/hash，不含 Prompt 正文',
  `evaluation_report_ref` varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `evaluation_report_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `effective_at` datetime(3) DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`bundle_id`),
  KEY `idx_ai_bundle_capability` (`tenant_id`,`capability_code`,`status`),
  KEY `idx_ai_bundle_hash` (`bundle_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 发布包';

CREATE TABLE IF NOT EXISTS `legal_ai_release_incident` (
  `incident_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `bundle_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `capability_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `metric_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `threshold_json` json DEFAULT NULL,
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'OPEN/SUSPENDED/RESOLVED',
  `reason` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`incident_id`),
  KEY `idx_ai_incident_bundle` (`bundle_id`,`status`),
  KEY `idx_ai_incident_capability` (`tenant_id`,`capability_code`,`create_dt`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 发布熔断事件';

CREATE TABLE IF NOT EXISTS `legal_ai_review_decision` (
  `decision_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `task_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `decision_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `decision` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `reviewer` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `reason` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `object_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`decision_id`),
  KEY `idx_ai_review_decision_task` (`task_id`),
  KEY `idx_ai_review_decision_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 人工审核决策';

CREATE TABLE IF NOT EXISTS `legal_ai_review_task` (
  `task_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `decision_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'QUALITY_SAMPLE/RELEASE_APPROVAL/EXTERNAL_SIGNOFF/BUSINESS_CONFIRMATION',
  `object_ref` varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `object_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `assignee` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`task_id`),
  KEY `idx_ai_review_task_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`),
  KEY `idx_ai_review_task_run` (`run_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 人工审核任务';

CREATE TABLE IF NOT EXISTS `legal_ai_rollout_rule` (
  `rule_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `bundle_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `capability_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `percent` int DEFAULT NULL COMMENT '灰度比例 0-100',
  `whitelist_json` json DEFAULT NULL,
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`rule_id`),
  KEY `idx_ai_rollout_bundle` (`bundle_id`),
  KEY `idx_ai_rollout_capability` (`tenant_id`,`capability_code`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 灰度规则';

CREATE TABLE IF NOT EXISTS `legal_ai_tool_invocation` (
  `invocation_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `span_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'demo-tenant',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tool_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `action` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `data_domain` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `policy_version` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `decision` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'ALLOW/DENY/TOOL_POLICY_VIOLATION',
  `request_digest` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '不含原始敏感参数',
  `response_digest` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `safe_tags_json` json DEFAULT NULL,
  `budget_json` json DEFAULT NULL COMMENT '剩余次数/字节/时间',
  `result` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `elapsed_ms` bigint DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`invocation_id`),
  KEY `idx_ai_tool_run` (`run_id`),
  KEY `idx_ai_tool_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Platform 工具授权与调用收据';

CREATE TABLE IF NOT EXISTS `legal_authority_article` (
  `article_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `catalog_version` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `authority_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `article_no` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `article_text` mediumtext COLLATE utf8mb4_unicode_ci NOT NULL,
  `citation_text` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL,
  `authority_level` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL,
  `effective_status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `version_hash` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `review_status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `reviewed_at` datetime NOT NULL,
  PRIMARY KEY (`article_id`,`catalog_version`),
  UNIQUE KEY `uk_authority_article_version` (`authority_id`,`article_no`,`version_hash`,`catalog_version`),
  KEY `idx_article_release` (`catalog_version`,`review_status`,`authority_level`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `legal_authority_article_staging` (
  `staging_id` bigint NOT NULL AUTO_INCREMENT,
  `authority_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `authority_name` varchar(256) COLLATE utf8mb4_unicode_ci NOT NULL,
  `article_no` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `article_text` mediumtext COLLATE utf8mb4_unicode_ci NOT NULL,
  `citation_text` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `proposed_level` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'B_SUPPORTING',
  `source_url` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `review_status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING',
  `review_note` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `reviewed_at` datetime DEFAULT NULL,
  PRIMARY KEY (`staging_id`),
  KEY `idx_staging_status` (`review_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='法源候选暂存；未核验不得进入 A_PRIMARY 发布集';

CREATE TABLE IF NOT EXISTS `legal_authority_catalog` (
  `authority_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `catalog_version` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `authority_name` varchar(256) COLLATE utf8mb4_unicode_ci NOT NULL,
  `authority_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `authority_level` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL,
  `effective_from` date DEFAULT NULL,
  `effective_to` date DEFAULT NULL,
  `current_version_hash` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `source_url` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `review_status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `updated_at` datetime NOT NULL,
  PRIMARY KEY (`authority_id`,`catalog_version`),
  KEY `idx_authority_release` (`catalog_version`,`review_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `legal_authority_release` (
  `catalog_version` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'DRAFT|PUBLISHED|SUPERSEDED',
  `publisher` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `note` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `published_at` datetime DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`catalog_version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='法源目录发布版本';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_action` (
  `session_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '案情分析会话ID',
  `action_id` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '客户端动作唯一ID',
  `revision` bigint NOT NULL COMMENT '动作所属 input/fact/issue revision',
  `action` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '统一 nextStep 动作',
  `action_type` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '非 nextStep 写动作类型',
  `revision_layer` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'INPUT/FACT/ISSUE',
  `payload_fingerprint` char(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规范化请求 SHA-256',
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'RUNNING/RECOVERING_A/RECOVERING_B/PREPARED/EXTERNAL_APPLIED/EXTERNAL_PREPARED/SUCCEEDED/FAILED/CONFLICT',
  `response_json` mediumtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '首次动作的稳定响应',
  `error_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `error_message` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL,
  `update_dt` datetime(3) NOT NULL,
  `expire_dt` datetime(3) NOT NULL,
  PRIMARY KEY (`session_id`,`action_id`),
  KEY `idx_case_action_expire` (`expire_dt`),
  KEY `idx_case_action_status_update` (`status`,`update_dt`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案情分析跨实例动作幂等与原子 claim';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_execution_run` (
  `run_id` varchar(64) NOT NULL COMMENT '复用 CaseNodeRun.runId',
  `trace_id` varchar(64) NOT NULL COMMENT 'nextStep claim 时产生，异步透传',
  `parent_run_id` varchar(64) DEFAULT NULL,
  `tenant_id` varchar(64) NOT NULL DEFAULT 'demo-tenant',
  `owner_id` varchar(64) DEFAULT NULL,
  `session_id` varchar(64) NOT NULL,
  `action_id` varchar(64) DEFAULT NULL,
  `node_code` varchar(32) NOT NULL,
  `target_type` varchar(32) DEFAULT NULL,
  `target_ref` varchar(128) DEFAULT NULL,
  `input_revision` varchar(64) DEFAULT NULL,
  `status` varchar(32) NOT NULL COMMENT 'QUEUED/RUNNING/SUCCEEDED/FAILED/SUPERSEDED/FAILED_STALE/STALE',
  `attempt_no` int NOT NULL DEFAULT '1',
  `lease_expire_at` datetime(3) DEFAULT NULL,
  `queued_at` datetime(3) NOT NULL,
  `started_at` datetime(3) DEFAULT NULL,
  `finished_at` datetime(3) DEFAULT NULL,
  `prompt_manifest_hash` varchar(64) DEFAULT NULL,
  `model_policy_hash` varchar(64) DEFAULT NULL,
  `input_object_ref` varchar(128) DEFAULT NULL,
  `output_object_ref` varchar(128) DEFAULT NULL,
  `error_code` varchar(64) DEFAULT NULL,
  `error_message` varchar(500) DEFAULT NULL,
  `metrics_json` json DEFAULT NULL,
  `idempotency_key` varchar(191) DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`run_id`),
  UNIQUE KEY `uk_exec_run_idempotency` (`idempotency_key`),
  KEY `idx_exec_run_trace` (`trace_id`),
  KEY `idx_exec_run_session_tenant` (`tenant_id`,`session_id`,`node_code`,`status`),
  KEY `idx_exec_run_lease` (`status`,`lease_expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='P00-P11 唯一持久化运行事实';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_execution_span` (
  `span_id` varchar(64) NOT NULL,
  `run_id` varchar(64) NOT NULL,
  `parent_span_id` varchar(64) DEFAULT NULL,
  `tenant_id` varchar(64) NOT NULL DEFAULT 'demo-tenant',
  `session_id` varchar(64) NOT NULL,
  `stage_code` varchar(64) NOT NULL COMMENT '观测 Span，不是业务步骤',
  `sequence_no` int NOT NULL DEFAULT '0',
  `status` varchar(32) NOT NULL,
  `started_at` datetime(3) NOT NULL,
  `first_token_at` datetime(3) DEFAULT NULL,
  `finished_at` datetime(3) DEFAULT NULL,
  `provider` varchar(64) DEFAULT NULL,
  `model` varchar(128) DEFAULT NULL,
  `attempt_no` int NOT NULL DEFAULT '1',
  `cache_hit` tinyint(1) NOT NULL DEFAULT '0',
  `counters_json` json DEFAULT NULL,
  `input_digest` varchar(64) DEFAULT NULL,
  `output_digest` varchar(64) DEFAULT NULL,
  `error_code` varchar(64) DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`span_id`),
  KEY `idx_exec_span_run` (`run_id`,`sequence_no`),
  KEY `idx_exec_span_tenant` (`tenant_id`,`session_id`,`stage_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='节点内部观测 Span（无调度权）';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_p03_cache` (
  `cache_key` char(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'SHA-256: prompt+model+input+evidence+schema',
  `prompt_version` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `model_id` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `output_json` json NOT NULL,
  `quality_meta_json` json DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `expire_at` datetime(3) NOT NULL,
  PRIMARY KEY (`cache_key`),
  KEY `idx_expire_at` (`expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='P03 narrative content-address cache';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_prompt_manifest` (
  `manifest_hash` varchar(64) NOT NULL,
  `tenant_id` varchar(64) NOT NULL DEFAULT 'demo-tenant',
  `session_id` varchar(64) DEFAULT NULL,
  `run_id` varchar(64) DEFAULT NULL,
  `action_id` varchar(64) DEFAULT NULL,
  `node_code` varchar(32) NOT NULL,
  `p00_version` varchar(64) DEFAULT NULL,
  `node_prompt_version` varchar(64) DEFAULT NULL,
  `overlay_ids` varchar(256) DEFAULT NULL,
  `schema_hash` varchar(64) DEFAULT NULL,
  `model_policy_hash` varchar(64) DEFAULT NULL,
  `tool_policy_hash` varchar(64) DEFAULT NULL,
  `route_result` varchar(64) DEFAULT NULL,
  `model_name` varchar(128) DEFAULT NULL,
  `resolved_at` datetime(3) NOT NULL,
  `payload_json` json DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`manifest_hash`,`node_code`),
  KEY `idx_exec_manifest_run` (`run_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='一次执行冻结的 Prompt/模型/工具清单';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_quality_check` (
  `check_id` varchar(64) NOT NULL,
  `run_id` varchar(64) NOT NULL,
  `span_id` varchar(64) DEFAULT NULL,
  `tenant_id` varchar(64) NOT NULL DEFAULT 'demo-tenant',
  `session_id` varchar(64) NOT NULL,
  `node_code` varchar(32) NOT NULL,
  `rule_id` varchar(64) NOT NULL,
  `status` varchar(16) NOT NULL COMMENT 'PASS/WARN/BLOCK/NOT_EVALUATED',
  `evidence_ref` varchar(128) DEFAULT NULL,
  `repair_target` varchar(64) DEFAULT NULL,
  `detail_json` json DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`check_id`),
  KEY `idx_exec_qc_run` (`run_id`),
  KEY `idx_exec_qc_tenant` (`tenant_id`,`session_id`,`node_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='确定性检查收据，不含虚假总分';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_run` (
  `run_id` char(26) NOT NULL COMMENT '运行 ID',
  `workspace_id` char(26) NOT NULL COMMENT '工作区/百炼空间 ID',
  `knowledge_revision_no` bigint NOT NULL COMMENT '知识图谱版本号',
  `run_kind` varchar(32) NOT NULL COMMENT '运行种类',
  `requested_artifact` varchar(32) DEFAULT NULL COMMENT '请求产物类型',
  `status` varchar(24) NOT NULL COMMENT '状态',
  `attempt_no` smallint NOT NULL DEFAULT '0' COMMENT '尝试序号',
  `idempotency_key` char(64) NOT NULL COMMENT '幂等键',
  `requested_by` varchar(64) NOT NULL COMMENT '请求人',
  `lease_owner` varchar(128) DEFAULT NULL COMMENT '租约持有者',
  `lease_until` datetime(3) DEFAULT NULL COMMENT '租约到期时间',
  `started_at` datetime(3) DEFAULT NULL COMMENT '开始时间',
  `finished_at` datetime(3) DEFAULT NULL COMMENT '结束时间',
  `error_code` varchar(64) DEFAULT NULL COMMENT '错误码',
  `error_message` varchar(1024) DEFAULT NULL COMMENT '错误信息',
  `created_at` datetime(3) NOT NULL COMMENT '创建时间',
  `analysis_started_at` datetime(3) DEFAULT NULL COMMENT 'P02开始时间，不含P01',
  `analysis_deadline_at` datetime(3) DEFAULT NULL COMMENT 'P02-P11硬截止时间',
  `publishable` tinyint NOT NULL DEFAULT '0' COMMENT 'P11后可发布标记',
  `blocked_code` varchar(64) DEFAULT NULL COMMENT '最终阻断原因',
  PRIMARY KEY (`run_id`),
  UNIQUE KEY `uk_run_idempotency` (`workspace_id`,`idempotency_key`),
  KEY `idx_run_workspace_created` (`workspace_id`,`created_at` DESC,`run_id`),
  KEY `idx_run_status_created` (`status`,`created_at`,`run_id`),
  KEY `idx_run_lease` (`status`,`lease_until`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='V2 一次可恢复分析任务';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_session` (
  `session_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '会话 ID',
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '租户',
  `matter_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'Matter 工作空间，历史可为 legacy:{sessionId}',
  `owner_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '所有者',
  `title` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '标题',
  `step` int NOT NULL COMMENT '当前步骤',
  `status` int NOT NULL COMMENT '状态',
  `organize_rev` bigint DEFAULT NULL COMMENT '材料整理版本',
  `dispute_rev` bigint DEFAULT NULL COMMENT '争议焦点材料版本',
  `results_organize_rev` bigint DEFAULT NULL COMMENT '结果页整理材料版本',
  `results_dispute_rev` bigint DEFAULT NULL COMMENT '结果页争议焦点材料版本',
  `retrieval_run_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '检索运行 ID',
  `error_message` text COLLATE utf8mb4_unicode_ci COMMENT '错误信息',
  `snapshot_json` json NOT NULL COMMENT '会话快照 JSON',
  `row_version` bigint NOT NULL DEFAULT '0' COMMENT '乐观锁版本',
  `create_dt` datetime(3) NOT NULL COMMENT '创建时间',
  `update_dt` datetime(3) NOT NULL COMMENT '更新时间',
  PRIMARY KEY (`session_id`),
  KEY `idx_ca_session_update` (`update_dt`),
  KEY `idx_ca_session_status` (`status`,`update_dt`),
  KEY `idx_case_session_matter` (`tenant_id`,`matter_id`,`update_dt`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 案情分析会话（步骤与快照）';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_shard_run` (
  `shard_run_id` varchar(64) NOT NULL COMMENT '分片运行 ID',
  `session_id` varchar(64) NOT NULL COMMENT '会话 ID',
  `run_type` varchar(32) NOT NULL COMMENT '运行类型',
  `idempotency_key` varchar(128) NOT NULL COMMENT '幂等键',
  `shard_no` int NOT NULL COMMENT '分片序号',
  `shard_total` int NOT NULL COMMENT '分片总数',
  `input_ref_json` json NOT NULL COMMENT '分片输入引用 JSON',
  `status` varchar(32) NOT NULL COMMENT '状态',
  `attempt_count` int NOT NULL DEFAULT '0' COMMENT '已尝试次数',
  `output_json` longtext COMMENT '输出 JSON',
  `error_code` varchar(64) DEFAULT NULL COMMENT '错误码',
  `error_message` text COMMENT '错误信息',
  `cost_json` json DEFAULT NULL COMMENT '本分片成本 JSON',
  `lease_until` datetime(3) DEFAULT NULL COMMENT '租约到期时间',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`shard_run_id`),
  UNIQUE KEY `uk_case_shard_idempotency` (`session_id`,`run_type`,`idempotency_key`,`shard_no`),
  KEY `idx_case_shard_claim` (`status`,`lease_until`,`create_dt`),
  KEY `idx_case_shard_session` (`session_id`,`run_type`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案情分析可恢复分片运行记录';

CREATE TABLE IF NOT EXISTS `legal_case_analysis_tool_invocation` (
  `invocation_id` varchar(64) NOT NULL,
  `run_id` varchar(64) NOT NULL,
  `span_id` varchar(64) DEFAULT NULL,
  `tenant_id` varchar(64) NOT NULL DEFAULT 'demo-tenant',
  `session_id` varchar(64) NOT NULL,
  `node_code` varchar(32) DEFAULT NULL,
  `connector` varchar(64) DEFAULT NULL,
  `tool` varchar(64) DEFAULT NULL,
  `endpoint` varchar(256) DEFAULT NULL,
  `connector_version` varchar(64) DEFAULT NULL,
  `request_digest` varchar(64) DEFAULT NULL,
  `response_digest` varchar(64) DEFAULT NULL,
  `arguments_summary_json` json DEFAULT NULL,
  `transport_status` varchar(32) DEFAULT NULL,
  `elapsed_ms` bigint DEFAULT NULL,
  `candidate_count` int DEFAULT NULL,
  `accepted_count` int DEFAULT NULL,
  `rejected_count` int DEFAULT NULL,
  `reject_code` varchar(64) DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`invocation_id`),
  KEY `idx_exec_tool_run` (`run_id`),
  KEY `idx_exec_tool_tenant` (`tenant_id`,`session_id`,`node_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='MCP/连接器调用明细，归属既有 P 节点 run';

CREATE TABLE IF NOT EXISTS `legal_case_cause` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `version_id` bigint NOT NULL COMMENT '案由版本 ID',
  `case_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '案件类型（民事/刑事等）',
  `level_no` tinyint NOT NULL COMMENT '层级',
  `parent_id` bigint DEFAULT NULL COMMENT '父节点 ID',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '编码',
  `official_no` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '官方编号',
  `name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '名称',
  `full_path` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '案由全路径',
  `sort_no` int NOT NULL DEFAULT '0' COMMENT '排序号',
  `is_leaf` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否叶子节点',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `keywords` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关键词',
  `ext_json` json DEFAULT NULL COMMENT '扩展 JSON',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cause_code` (`version_id`,`code`),
  KEY `idx_cause_parent` (`parent_id`),
  KEY `idx_cause_type_level` (`case_type`,`level_no`),
  KEY `idx_cause_name` (`name`),
  KEY `idx_cause_version` (`version_id`)
) ENGINE=InnoDB AUTO_INCREMENT=1056 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案由树（民事四级）';

CREATE TABLE IF NOT EXISTS `legal_case_cause_version` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `case_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '案件类型（民事/刑事等）',
  `version_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规范版本编码',
  `title` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '标题',
  `effective_date` date DEFAULT NULL COMMENT '生效日期',
  `source_url` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '来源 URL',
  `doc_no` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '规范文号',
  `remark` text COLLATE utf8mb4_unicode_ci COMMENT '备注',
  `is_current` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否现行版本',
  `ext_json` json DEFAULT NULL COMMENT '扩展 JSON',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cause_ver` (`case_type`,`version_code`),
  KEY `idx_cause_ver_current` (`case_type`,`is_current`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案由规范版本';

CREATE TABLE IF NOT EXISTS `legal_case_material_evidence_ref` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `case_fact_id` varchar(64) NOT NULL,
  `case_fact_set_id` varchar(64) NOT NULL,
  `attachment_id` varchar(64) NOT NULL,
  `file_name` varchar(512) DEFAULT NULL,
  `page_from` int NOT NULL,
  `page_to` int NOT NULL,
  `fact_id` varchar(64) NOT NULL,
  `quote_text` text,
  `confidence` varchar(32) DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_case_material_evidence_set` (`case_fact_set_id`,`case_fact_id`),
  KEY `idx_case_material_evidence_fact` (`fact_id`)
) ENGINE=InnoDB AUTO_INCREMENT=6354 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案件级事实到原子事实的证据引用';

CREATE TABLE IF NOT EXISTS `legal_case_material_fact` (
  `case_fact_id` varchar(64) NOT NULL,
  `case_fact_set_id` varchar(64) NOT NULL,
  `fact_type` varchar(64) NOT NULL,
  `normalized_key` varchar(512) NOT NULL,
  `payload_json` json NOT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`case_fact_id`),
  KEY `idx_case_material_fact_set` (`case_fact_set_id`,`fact_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案件级归并事实';

CREATE TABLE IF NOT EXISTS `legal_case_material_fact_set` (
  `case_fact_set_id` varchar(64) NOT NULL,
  `session_id` varchar(64) NOT NULL,
  `version` char(64) NOT NULL,
  `status` varchar(32) NOT NULL COMMENT 'CASE_PROCESSING/CASE_BLOCKED/CASE_READY_WITH_RISKS/CASE_READY',
  `quality_json` json NOT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`case_fact_set_id`),
  UNIQUE KEY `uk_case_material_fact_set_version` (`session_id`,`version`),
  KEY `idx_case_material_fact_set_session` (`session_id`,`update_dt`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案件级材料事实集';

CREATE TABLE IF NOT EXISTS `legal_court` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `wenshu_id` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '裁判文书网导航 id',
  `wenshu_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '目录代码，最高法可空',
  `parent_wenshu_id` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '上级导航 id',
  `official_name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '官方名称',
  `level_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'SUPREME/HIGH/INTERMEDIATE/BASIC',
  `specialized` tinyint(1) NOT NULL DEFAULT '0' COMMENT '专门法院',
  `province_name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '省级区域短名',
  `province_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '导航省代码',
  `city_group` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '城市分组或专门法院',
  `search_text` varchar(1024) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '官方名+别称，供模糊检索',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `source` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'IMPORT' COMMENT 'IMPORT/MANUAL',
  `snapshot_at` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '采集时间',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_court_wenshu` (`province_code`,`wenshu_id`),
  KEY `idx_court_name` (`official_name`),
  KEY `idx_court_province_level` (`province_name`,`level_code`,`enabled`),
  KEY `idx_court_enabled` (`enabled`)
) ENGINE=InnoDB AUTO_INCREMENT=3542 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='全国法院目录';

CREATE TABLE IF NOT EXISTS `legal_court_alias` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `court_id` bigint NOT NULL COMMENT '法院 id',
  `alias` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '别称',
  `source` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'GENERATED' COMMENT 'GENERATED/MANUAL',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_court_alias` (`court_id`,`alias`),
  KEY `idx_court_alias_name` (`alias`)
) ENGINE=InnoDB AUTO_INCREMENT=3806 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='法院别称';

CREATE TABLE IF NOT EXISTS `legal_dashscope_config` (
  `id` tinyint NOT NULL DEFAULT '1' COMMENT '主键',
  `api_key` varchar(1024) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'API 密钥',
  `base_url` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '服务根地址',
  `compatible_base_url` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'OpenAI 兼容网关地址',
  `workspace_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '工作区/百炼空间 ID',
  `remark` varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='阿里云百炼 DashScope 全局凭证（回落表）';

CREATE TABLE IF NOT EXISTS `legal_eval_run` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `session_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '会话 ID',
  `execution_run_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联 ExecutionRun',
  `trace_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联 ExecutionTrace',
  `manifest_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `input_digest` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `output_digest` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `checkpoint` tinyint NOT NULL COMMENT '评测检查点序号',
  `scorecard_id` bigint DEFAULT NULL COMMENT '打分表 ID',
  `sample_id` bigint DEFAULT NULL COMMENT '样例 ID',
  `prompt_versions` varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '当时 Prompt 版本摘要',
  `model_id` bigint DEFAULT NULL COMMENT '模型 ID',
  `model_name` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '模型名称',
  `input_json` longtext COLLATE utf8mb4_unicode_ci COMMENT '输入 JSON',
  `output_json` longtext COLLATE utf8mb4_unicode_ci COMMENT '输出 JSON',
  `expected_json` longtext COLLATE utf8mb4_unicode_ci COMMENT '期望输出 JSON',
  `ai_scores_json` json DEFAULT NULL COMMENT 'AI 分项得分 JSON',
  `ai_total` decimal(8,2) DEFAULT NULL COMMENT 'AI 总分',
  `ai_reason` text COLLATE utf8mb4_unicode_ci COMMENT 'AI 打分理由',
  `ai_status` tinyint NOT NULL DEFAULT '0' COMMENT 'AI 评测状态',
  `user_scores_json` json DEFAULT NULL COMMENT '用户分项得分 JSON',
  `user_total` decimal(8,2) DEFAULT NULL COMMENT '用户总分',
  `user_comment` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '用户评语',
  `user_scorer` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '用户打分人',
  `user_scored_at` timestamp NULL DEFAULT NULL COMMENT '用户打分时间',
  `duration_ms` int DEFAULT NULL COMMENT '耗时（毫秒）',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_ca_eval_run_sid` (`session_id`,`checkpoint`,`create_dt`),
  KEY `idx_ca_eval_run_cp` (`checkpoint`,`create_dt`),
  KEY `idx_ca_eval_run_ai` (`ai_status`,`create_dt`)
) ENGINE=InnoDB AUTO_INCREMENT=1281 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案情分析旁路评测记录（AI 分+用户分）';

CREATE TABLE IF NOT EXISTS `legal_eval_sample` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '名称',
  `checkpoint` tinyint NOT NULL COMMENT '评测检查点序号',
  `cause_name` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '案由名称',
  `input_json` longtext COLLATE utf8mb4_unicode_ci COMMENT '输入 JSON',
  `expected_json` longtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '期望输出 JSON',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `remark` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_ca_eval_sample_cp` (`checkpoint`,`enabled`)
) ENGINE=InnoDB AUTO_INCREMENT=61 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案情分析评测样例标注';

CREATE TABLE IF NOT EXISTS `legal_eval_scorecard` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '编码',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '名称',
  `checkpoint` tinyint NOT NULL COMMENT '评测检查点序号',
  `dimensions_json` json NOT NULL COMMENT '评分维度 JSON',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `current_flag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否当前生效',
  `remark` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ca_eval_sc_code` (`code`),
  KEY `idx_ca_eval_sc_cp` (`checkpoint`,`current_flag`,`enabled`)
) ENGINE=InnoDB AUTO_INCREMENT=35 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案情分析评测打分表';

CREATE TABLE IF NOT EXISTS `legal_llm_token_usage` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `stage_code` smallint NOT NULL COMMENT '阶段编码',
  `channel_code` tinyint NOT NULL COMMENT '调用渠道编码',
  `model_name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '' COMMENT '模型名称',
  `session_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '会话 ID',
  `attachment_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '附件 ID',
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '租户',
  `aggregate_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '聚合类型 CASE_ANALYSIS/DRAFT/...',
  `aggregate_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '聚合 ID（通常=sessionId）',
  `run_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '平台/节点 Run ID',
  `platform_stage_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '平台阶段码 ANALYSIS_P05 等',
  `release_bundle_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '冻结的 ReleaseBundle',
  `workflow_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '工作流编码',
  `alias_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '节点/Agent 别名（如 P00）',
  `prompt_version_no` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'Prompt 版本号',
  `prompt_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'Prompt 哈希',
  `prompt_tokens` int NOT NULL DEFAULT '0' COMMENT '提示 token 数',
  `completion_tokens` int NOT NULL DEFAULT '0' COMMENT '补全 token 数',
  `total_tokens` int NOT NULL DEFAULT '0' COMMENT '总 token 数',
  `duration_ms` int NOT NULL DEFAULT '0' COMMENT '耗时（毫秒）',
  `status_code` tinyint NOT NULL COMMENT '状态码',
  `error_type` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '错误类型',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_llm_usage_stage_dt` (`stage_code`,`create_dt`),
  KEY `idx_llm_usage_session` (`session_id`,`stage_code`),
  KEY `idx_llm_usage_attachment` (`attachment_id`),
  KEY `idx_llm_token_usage_prompt` (`workflow_code`,`alias_code`,`prompt_version_no`),
  KEY `idx_llm_usage_attach_stage` (`attachment_id`,`stage_code`),
  KEY `idx_legal_llm_token_usage_prompt` (`workflow_code`,`alias_code`,`prompt_version_no`),
  KEY `idx_llm_usage_run` (`run_id`,`stage_code`),
  KEY `idx_llm_usage_aggregate` (`tenant_id`,`aggregate_type`,`aggregate_id`),
  KEY `idx_llm_usage_bundle` (`release_bundle_id`,`create_dt`)
) ENGINE=InnoDB AUTO_INCREMENT=2555 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='LLM token 消耗明细（仅记录，不计费）';

CREATE TABLE IF NOT EXISTS `legal_llm_token_usage_session` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `session_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '会话 ID',
  `biz_type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '案情分析' COMMENT '业务类型',
  `call_count` int NOT NULL DEFAULT '0' COMMENT '调用次数',
  `prompt_tokens` int NOT NULL DEFAULT '0' COMMENT '提示 token 数',
  `completion_tokens` int NOT NULL DEFAULT '0' COMMENT '补全 token 数',
  `total_tokens` int NOT NULL DEFAULT '0' COMMENT '总 token 数',
  `stage_breakdown_json` longtext COLLATE utf8mb4_unicode_ci COMMENT '各阶段 token 拆分 JSON',
  `material_attachment_count` int NOT NULL DEFAULT '0' COMMENT '材料附件数',
  `material_call_count` int NOT NULL DEFAULT '0' COMMENT '材料相关调用次数',
  `material_total_tokens` int NOT NULL DEFAULT '0' COMMENT '材料相关 token 合计',
  `material_missing_count` int NOT NULL DEFAULT '0' COMMENT '材料缺失次数',
  `regen_count` int NOT NULL DEFAULT '0' COMMENT '重生成次数',
  `finalized` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否已封账',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_llm_usage_session` (`session_id`),
  KEY `idx_llm_usage_session_biz_update` (`biz_type`,`update_dt`)
) ENGINE=InnoDB AUTO_INCREMENT=445 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='会话 token 汇总（仅记录，不计费）';

CREATE TABLE IF NOT EXISTS `legal_material` (
  `material_id` char(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '材料资产 ID',
  `content_hash` char(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '内容哈希',
  `file_name` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '文件名',
  `source_format` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '来源格式',
  `latest_attachment_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '最新附件 ID',
  `update_dt` datetime(3) NOT NULL COMMENT '更新时间',
  PRIMARY KEY (`material_id`),
  UNIQUE KEY `uk_material_hash` (`content_hash`),
  KEY `idx_material_attachment` (`latest_attachment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='材料资产索引（同内容跨附件去重）';

CREATE TABLE IF NOT EXISTS `legal_material_atomic_fact` (
  `fact_id` varchar(64) NOT NULL COMMENT '原子事实 ID',
  `attachment_id` varchar(64) NOT NULL COMMENT '附件 ID',
  `material_version` varchar(256) NOT NULL COMMENT '确认稿+提取器版本指纹',
  `segment_id` varchar(64) NOT NULL COMMENT '页段 ID',
  `fact_type` varchar(64) NOT NULL COMMENT '事实类型',
  `fact_key` varchar(80) NOT NULL COMMENT '事实键',
  `payload_json` json NOT NULL COMMENT '载荷 JSON',
  `page_from` int NOT NULL COMMENT '起始页（含）',
  `page_to` int NOT NULL COMMENT '结束页（含）',
  `quote_text` text COMMENT '原文摘录',
  `confidence` decimal(5,4) DEFAULT NULL COMMENT '置信度',
  `status` varchar(32) NOT NULL COMMENT '状态',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`fact_id`),
  UNIQUE KEY `uk_material_fact_version` (`attachment_id`,`material_version`,`fact_key`,`segment_id`),
  KEY `idx_material_fact_lookup` (`attachment_id`,`material_version`,`fact_type`,`page_from`),
  KEY `idx_material_fact_segment` (`segment_id`),
  KEY `idx_material_fact_page` (`attachment_id`,`material_version`,`page_from`,`fact_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='材料原子事实（可按 factId 取证）';

CREATE TABLE IF NOT EXISTS `legal_material_attachment` (
  `attachment_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '附件 ID',
  `file_name` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '文件名',
  `content_type` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'MIME 类型',
  `storage_key` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '存储键',
  `content_hash` char(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内容哈希',
  `extract_status` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '抽取状态',
  `polished_text` mediumtext COLLATE utf8mb4_unicode_ci COMMENT '润色后正文',
  `message` text COLLATE utf8mb4_unicode_ci COMMENT '处理消息',
  `organized_text` mediumtext COLLATE utf8mb4_unicode_ci COMMENT '整理后正文',
  `organize_status` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '整理状态',
  `organize_mode` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '整理模式（PAGE_FACTS/CONFIRMED/单批/分块等）',
  `organize_chunk_count` int DEFAULT NULL COMMENT '整理分块数',
  `digest_strategy` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '摘要策略',
  `digest_priority_page_count` int DEFAULT NULL COMMENT '摘要优先页数',
  `digest_index_page_count` int DEFAULT NULL COMMENT '摘要索引页数',
  `recognize_done_pages` int DEFAULT NULL COMMENT '已识别页数',
  `recognize_total_pages` int DEFAULT NULL COMMENT '待识别总页数',
  `page_preview_json` json DEFAULT NULL COMMENT '页预览 JSON',
  `row_version` bigint NOT NULL DEFAULT '0' COMMENT '乐观锁版本',
  `update_dt` datetime(3) NOT NULL COMMENT '更新时间',
  `organize_input_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '整理输入哈希',
  `organize_version` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '整理器版本',
  `material_card_cache_hit` tinyint(1) DEFAULT NULL COMMENT '材料卡片是否命中缓存',
  `fact_pack_json` longtext COLLATE utf8mb4_unicode_ci COMMENT '结构化材料事实包',
  PRIMARY KEY (`attachment_id`),
  KEY `idx_attachment_hash` (`content_hash`),
  KEY `idx_attachment_status` (`extract_status`,`update_dt`),
  KEY `idx_legal_material_attachment_organize_version` (`organize_version`(128))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案情/文书材料附件元数据与识别进度';

CREATE TABLE IF NOT EXISTS `legal_material_confirmation_audit` (
  `audit_id` varchar(64) NOT NULL,
  `attachment_id` varchar(64) NOT NULL,
  `material_version` varchar(256) DEFAULT NULL COMMENT '确认稿+提取器版本指纹',
  `candidate_id` varchar(64) DEFAULT NULL,
  `operator_id` varchar(64) DEFAULT NULL,
  `action` varchar(64) NOT NULL,
  `original_value` text,
  `corrected_value` text,
  `reason` varchar(512) DEFAULT NULL,
  `version` int DEFAULT NULL,
  `operated_at` datetime(3) NOT NULL,
  PRIMARY KEY (`audit_id`),
  KEY `idx_material_confirm_audit_attach` (`attachment_id`,`material_version`,`operated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='P02 确认/修正审计';

CREATE TABLE IF NOT EXISTS `legal_material_coverage` (
  `attachment_id` varchar(64) NOT NULL COMMENT '附件 ID',
  `material_version` varchar(256) NOT NULL COMMENT '确认稿+提取器版本指纹',
  `page_total` int NOT NULL COMMENT '总页数',
  `page_ocr_success` int NOT NULL DEFAULT '0' COMMENT 'OCR 成功页数',
  `page_extracted` int NOT NULL DEFAULT '0' COMMENT '已抽取页数',
  `page_uncovered_json` json DEFAULT NULL COMMENT '未覆盖页 JSON',
  `required_fact_json` json DEFAULT NULL COMMENT '必提取事实 JSON',
  `status` varchar(32) NOT NULL COMMENT '状态',
  `reason` text COMMENT '原因',
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`attachment_id`,`material_version`),
  KEY `idx_material_coverage_attach_dt` (`attachment_id`,`update_dt`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='材料覆盖率与下游准入门禁';

CREATE TABLE IF NOT EXISTS `legal_material_field_candidate` (
  `candidate_id` varchar(64) NOT NULL,
  `case_id` varchar(64) DEFAULT NULL,
  `attachment_id` varchar(64) NOT NULL,
  `file_name` varchar(512) DEFAULT NULL,
  `page_no` int NOT NULL,
  `block_id` varchar(64) DEFAULT NULL,
  `field_type` varchar(64) NOT NULL,
  `raw_value` text,
  `normalized_value` text,
  `ai_original_value` text,
  `confidence` decimal(6,4) DEFAULT NULL,
  `candidate_status` varchar(32) NOT NULL,
  `quote` text,
  `bbox_json` json DEFAULT NULL,
  `risk_tags_json` json DEFAULT NULL,
  `version` int NOT NULL DEFAULT '1',
  `review_priority` varchar(8) DEFAULT NULL,
  `absence_reason` varchar(32) DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`candidate_id`),
  UNIQUE KEY `uk_material_field_attach_page_type_raw` (`attachment_id`,`page_no`,`field_type`,`candidate_id`),
  KEY `idx_material_field_attach` (`attachment_id`,`field_type`,`candidate_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='P01/P02 字段候选';

CREATE TABLE IF NOT EXISTS `legal_material_ocr_shard` (
  `shard_id` varchar(64) NOT NULL COMMENT 'OCR 分片 ID',
  `attachment_id` varchar(64) NOT NULL COMMENT '附件 ID',
  `storage_key` varchar(1024) NOT NULL COMMENT '存储键',
  `page_from` int NOT NULL COMMENT '起始页（含）',
  `page_to` int NOT NULL COMMENT '结束页（含）',
  `status` varchar(32) NOT NULL COMMENT '状态',
  `attempt_count` int NOT NULL DEFAULT '0' COMMENT '已尝试次数',
  `lease_until` datetime(3) DEFAULT NULL COMMENT '租约到期时间',
  `error_message` text COMMENT '错误信息',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`shard_id`),
  UNIQUE KEY `uk_material_ocr_range` (`attachment_id`,`page_from`,`page_to`),
  KEY `idx_material_ocr_claim` (`status`,`lease_until`,`create_dt`),
  KEY `idx_material_ocr_attach_status_page` (`attachment_id`,`status`,`page_from`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='材料 OCR 页范围分片任务';

CREATE TABLE IF NOT EXISTS `legal_material_page_quality` (
  `attachment_id` varchar(64) NOT NULL,
  `page_no` int NOT NULL,
  `usability` varchar(32) NOT NULL,
  `readability_score` decimal(6,4) DEFAULT NULL,
  `ocr_confidence` decimal(6,4) DEFAULT NULL,
  `quality_flags_json` json DEFAULT NULL,
  `text_block_count` int DEFAULT NULL,
  `review_priority` varchar(8) DEFAULT NULL,
  `source_hash` varchar(32) DEFAULT NULL,
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`attachment_id`,`page_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='P01 页质量评估';

CREATE TABLE IF NOT EXISTS `legal_material_page_segment` (
  `segment_id` varchar(64) NOT NULL COMMENT '页段 ID',
  `attachment_id` varchar(64) NOT NULL COMMENT '附件 ID',
  `material_version` varchar(256) NOT NULL COMMENT '确认稿+提取器版本指纹',
  `page_from` int NOT NULL COMMENT '起始页（含）',
  `page_to` int NOT NULL COMMENT '结束页（含）',
  `segment_no` int NOT NULL COMMENT '页段序号',
  `source_hash` char(64) NOT NULL COMMENT '来源哈希',
  `source_text` longtext NOT NULL COMMENT '来源正文',
  `status` varchar(32) NOT NULL COMMENT '状态',
  `attempt_count` int NOT NULL DEFAULT '0' COMMENT '已尝试次数',
  `coverage_json` json DEFAULT NULL COMMENT '覆盖率明细 JSON',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`segment_id`),
  UNIQUE KEY `uk_material_segment_version` (`attachment_id`,`material_version`,`segment_no`),
  KEY `idx_material_segment_status` (`attachment_id`,`material_version`,`status`,`segment_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='确认稿页段（超大材料 map 与断点续跑）';

CREATE TABLE IF NOT EXISTS `legal_material_recognition_cache` (
  `cache_key` varchar(512) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '缓存键',
  `content_hash` char(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '内容哈希',
  `pipeline_version` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '识别流水线版本',
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '状态',
  `page_total` int NOT NULL COMMENT '总页数',
  `page_success` int NOT NULL COMMENT '成功页数',
  `result_json` longtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '识别结果 JSON',
  `expires_at` datetime(3) DEFAULT NULL COMMENT '过期时间',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`cache_key`),
  KEY `idx_recognition_hash` (`content_hash`),
  KEY `idx_recognition_expire` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='材料识别结果缓存（多实例复用）';

CREATE TABLE IF NOT EXISTS `legal_material_upload_part` (
  `upload_id` varchar(64) NOT NULL COMMENT '上传会话 ID',
  `part_no` int NOT NULL COMMENT '分片序号',
  `size_bytes` bigint NOT NULL COMMENT '分片大小（字节）',
  `sha256` char(64) NOT NULL COMMENT 'SHA-256',
  `object_key` varchar(1024) NOT NULL COMMENT '对象存储键',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`upload_id`,`part_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='材料分片上传分片';

CREATE TABLE IF NOT EXISTS `legal_material_upload_session` (
  `upload_id` varchar(64) NOT NULL COMMENT '上传会话 ID',
  `file_name` varchar(512) NOT NULL COMMENT '文件名',
  `content_type` varchar(128) DEFAULT NULL COMMENT 'MIME 类型',
  `total_parts` int NOT NULL COMMENT '分片总数',
  `total_bytes` bigint NOT NULL COMMENT '总字节数',
  `status` varchar(32) NOT NULL COMMENT '状态',
  `storage_key` varchar(1024) DEFAULT NULL COMMENT '存储键',
  `completion_response_json` longtext COMMENT '完成响应快照，用于 uploadId 严格幂等重放',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`upload_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='材料分片上传会话';

CREATE TABLE IF NOT EXISTS `legal_material_user_revision` (
  `revision_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '确认稿版本 ID',
  `attachment_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '附件 ID',
  `revision_no` int NOT NULL COMMENT '版本序号',
  `confirmed_text` longtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '律师确认正文',
  `reviewer_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '复核人 ID',
  `source_pipeline_version` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '来源流水线版本',
  `current_flag` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否当前生效',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `action_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '跨库 write action id；重试不得新增版本',
  PRIMARY KEY (`revision_id`),
  UNIQUE KEY `uk_material_revision_no` (`attachment_id`,`revision_no`),
  UNIQUE KEY `uk_material_revision_action` (`attachment_id`,`action_id`),
  KEY `idx_material_revision_current` (`attachment_id`,`current_flag`,`create_dt`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='材料用户确认稿版本';

CREATE TABLE IF NOT EXISTS `legal_model_config` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `provider_id` bigint NOT NULL COMMENT '提供商 ID',
  `model_name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '模型名称',
  `model_key` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '模型键',
  `model_type` varchar(50) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '模型类型（chat/embedding 等）',
  `description` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '说明',
  `api_key` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'API 密钥',
  `api_endpoint` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'API 端点',
  `config_json` text COLLATE utf8mb4_unicode_ci COMMENT '扩展配置 JSON',
  `owner_id` bigint DEFAULT NULL COMMENT '所有者 ID',
  `scope` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'GLOBAL' COMMENT '作用域',
  `is_default` tinyint(1) DEFAULT '0' COMMENT '是否默认',
  `is_enabled` tinyint(1) DEFAULT '1' COMMENT '是否启用',
  `created_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `fk_provider_id` (`provider_id`) USING BTREE,
  KEY `idx_provider_model_type` (`provider_id`,`model_type`) USING BTREE,
  KEY `idx_model_type_enabled` (`model_type`,`is_enabled`) USING BTREE,
  KEY `idx_owner_id` (`owner_id`) USING BTREE,
  KEY `idx_is_default` (`is_default`) USING BTREE,
  KEY `idx_scope` (`scope`) USING BTREE
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='AI 模型配置（含密钥与端点）';

CREATE TABLE IF NOT EXISTS `legal_model_provider` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `provider_name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '提供商名称',
  `provider_key` varchar(50) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '提供商键',
  `protocol` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'dashscope' COMMENT 'dashscope 等',
  `description` text COLLATE utf8mb4_unicode_ci COMMENT '说明',
  `api_key` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'API 密钥',
  `api_endpoint` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'API 端点',
  `compatible_base_url` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'OpenAI 兼容网关地址',
  `workspace_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '工作区/百炼空间 ID',
  `icon_url` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '图标 URL',
  `is_enabled` tinyint(1) DEFAULT '1' COMMENT '是否启用',
  `created_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_provider_name` (`provider_name`) USING BTREE,
  UNIQUE KEY `uk_provider_key` (`provider_key`) USING BTREE,
  KEY `idx_provider_key` (`provider_key`) USING BTREE,
  KEY `idx_is_enabled` (`is_enabled`) USING BTREE
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='AI 模型提供商';

CREATE TABLE IF NOT EXISTS `legal_ocr_review_task` (
  `task_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '任务 ID',
  `attachment_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '附件 ID',
  `recognition_cache_key` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '识别缓存键',
  `page_no` int NOT NULL COMMENT '页码',
  `field_id` varchar(96) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '字段 ID',
  `block_id` varchar(96) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '版面块 ID',
  `field_type` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '字段类型',
  `reason` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '原因',
  `priority` varchar(8) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '优先级',
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '状态',
  `source_text` text COLLATE utf8mb4_unicode_ci COMMENT '来源正文',
  `suggested_value` text COLLATE utf8mb4_unicode_ci COMMENT '建议值',
  `confirmed_value` text COLLATE utf8mb4_unicode_ci COMMENT '确认后的值',
  `bbox_json` json DEFAULT NULL COMMENT '框选坐标 JSON',
  `evidence_json` json DEFAULT NULL COMMENT '证据 JSON',
  `reviewer_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '复核人 ID',
  `reviewed_at` datetime(3) DEFAULT NULL COMMENT '复核时间',
  `create_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `update_dt` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`task_id`),
  KEY `idx_ocr_review_status` (`status`,`priority`,`create_dt`),
  KEY `idx_ocr_review_attachment` (`attachment_id`,`page_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='OCR 风险复核任务（律师确认）';

CREATE TABLE IF NOT EXISTS `legal_pku_account` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name` varchar(128) NOT NULL COMMENT '名称',
  `authorization` varchar(512) NOT NULL COMMENT '授权 Token',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `is_default` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否默认',
  `is_enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `last_test_ok` tinyint(1) DEFAULT NULL COMMENT '最近连通测试是否成功',
  `last_test_msg` varchar(500) DEFAULT NULL COMMENT '最近连通测试信息',
  `last_test_dt` timestamp NULL DEFAULT NULL COMMENT '最近连通测试时间',
  `created_dt` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_dt` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pkulaw_name` (`name`),
  KEY `idx_pkulaw_default` (`is_default`,`is_enabled`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='北大法宝 MCP 账号';

CREATE TABLE IF NOT EXISTS `legal_pku_case_doc` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `case_no` varchar(128) NOT NULL COMMENT '案号',
  `title` varchar(512) DEFAULT NULL COMMENT '标题',
  `court` varchar(256) DEFAULT NULL COMMENT '法院',
  `court_level` varchar(32) DEFAULT NULL COMMENT '法院层级',
  `region_province` varchar(64) DEFAULT NULL COMMENT '省份',
  `region_city` varchar(64) DEFAULT NULL COMMENT '地市',
  `region_district` varchar(64) DEFAULT NULL COMMENT '区县',
  `cause_name` varchar(128) DEFAULT NULL COMMENT '案由名称',
  `cause_code` varchar(64) DEFAULT NULL COMMENT '案由编码',
  `doc_type` varchar(64) DEFAULT NULL COMMENT '文书类型',
  `case_type` varchar(64) DEFAULT NULL COMMENT '案件类型（民事/刑事等）',
  `procedure_name` varchar(64) DEFAULT NULL COMMENT '审理程序',
  `decision_date` varchar(32) DEFAULT NULL COMMENT '裁判日期（原文）',
  `decision_date_dt` date DEFAULT NULL COMMENT '裁判日期',
  `issue_date` varchar(32) DEFAULT NULL COMMENT '发布日期（原文）',
  `issue_date_dt` date DEFAULT NULL COMMENT '发布日期',
  `trial_process` mediumtext COMMENT '审理经过',
  `plaintiff_claims` mediumtext COMMENT '原告诉请',
  `defense_viewpoint` mediumtext COMMENT '辩方观点',
  `case_overview` mediumtext COMMENT '案件概述',
  `court_opinion` mediumtext COMMENT '裁判理由/本院认为',
  `judgment_result` mediumtext COMMENT '裁判结果',
  `first_hit_dt` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次命中入库时间',
  `last_hit_dt` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近命中时间',
  `hit_count` int NOT NULL DEFAULT '1' COMMENT '命中次数',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_case_no` (`case_no`),
  UNIQUE KEY `uk_pkulaw_doc_new_case_no` (`case_no`),
  KEY `idx_cause_region` (`cause_name`,`region_province`,`region_city`),
  KEY `idx_court_cause` (`court`,`cause_name`),
  KEY `idx_decision` (`decision_date_dt`)
) ENGINE=InnoDB AUTO_INCREMENT=773 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='北大法宝案例主表（文书头字段+正文段落）';

CREATE TABLE IF NOT EXISTS `legal_pku_case_judge` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `case_id` bigint NOT NULL COMMENT '案例主表 ID',
  `name` varchar(64) NOT NULL COMMENT '名称',
  `sort_no` int NOT NULL DEFAULT '0' COMMENT '排序号',
  `role` tinyint NOT NULL COMMENT '角色',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_case_role_name` (`case_id`,`role`,`name`),
  KEY `idx_case_id` (`case_id`),
  KEY `idx_name` (`name`),
  CONSTRAINT `fk_judge_case` FOREIGN KEY (`case_id`) REFERENCES `legal_pku_case_doc` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=149 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案例审判人员子表';

CREATE TABLE IF NOT EXISTS `legal_pku_case_law` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `case_id` bigint NOT NULL COMMENT '案例主表 ID',
  `law_text` varchar(512) NOT NULL COMMENT '法条原文',
  `law_name` varchar(256) DEFAULT NULL COMMENT '法规名称',
  `article_no` varchar(128) DEFAULT NULL COMMENT '法条条号',
  `sort_no` int NOT NULL DEFAULT '0' COMMENT '排序号',
  PRIMARY KEY (`id`),
  KEY `idx_case_id` (`case_id`),
  KEY `idx_law_name` (`law_name`),
  CONSTRAINT `fk_law_case` FOREIGN KEY (`case_id`) REFERENCES `legal_pku_case_doc` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=534 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案例引用法条子表';

CREATE TABLE IF NOT EXISTS `legal_pku_case_party` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `case_id` bigint NOT NULL COMMENT '案例主表 ID',
  `name` varchar(256) DEFAULT NULL COMMENT '名称',
  `detail` varchar(1024) DEFAULT NULL COMMENT '详情',
  `sort_no` int NOT NULL DEFAULT '0' COMMENT '排序号',
  `role` tinyint NOT NULL COMMENT '角色',
  PRIMARY KEY (`id`),
  KEY `idx_case_id` (`case_id`),
  KEY `idx_role_name` (`role`,`name`),
  CONSTRAINT `fk_party_case` FOREIGN KEY (`case_id`) REFERENCES `legal_pku_case_doc` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=711 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='案例当事人子表';

CREATE TABLE IF NOT EXISTS `legal_prompt_agent_version` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `workflow_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '工作流编码',
  `alias_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '节点/Agent 别名（如 P00）',
  `agent_key` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'Agent 键',
  `version_no` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '版本号',
  `version_label` varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '版本标签',
  `description` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '说明',
  `node_json` longtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '单节点 Prompt JSON',
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PUBLISHED' COMMENT '状态',
  `current_flag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否当前生效',
  `publisher` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '发布人',
  `published_at` timestamp NULL DEFAULT NULL COMMENT '发布时间',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ca_agent_ver` (`workflow_code`,`alias_code`,`version_no`),
  KEY `idx_ca_agent_ver_current` (`workflow_code`,`alias_code`,`current_flag`)
) ENGINE=InnoDB AUTO_INCREMENT=337 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案情分析 Prompt：包×Agent 已发布版本';

CREATE TABLE IF NOT EXISTS `legal_prompt_fallback` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `prompt_key` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '兜底 Prompt 键',
  `domain` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '业务域',
  `alias_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '节点/Agent 别名（如 P00）',
  `system_text` longtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '系统提示正文',
  `segments_json` json DEFAULT NULL COMMENT '分段 JSON',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `remark` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_prompt_fallback_key` (`prompt_key`),
  UNIQUE KEY `uk_prompt_fallback_domain_alias` (`domain`,`alias_code`)
) ENGINE=InnoDB AUTO_INCREMENT=354 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Prompt 最后一跳兜底（非运营发版）';

CREATE TABLE IF NOT EXISTS `legal_prompt_global_model` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `test_model_id` bigint DEFAULT NULL COMMENT '测试模型 ID',
  `effective_model_id` bigint DEFAULT NULL COMMENT '生产生效模型 ID',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `ocr_model_id` bigint DEFAULT NULL COMMENT 'OCR 模型 ID',
  `embedding_model_id` bigint DEFAULT NULL COMMENT '向量模型 ID',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案情分析全局测试/生效模型';

CREATE TABLE IF NOT EXISTS `legal_prompt_version` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `workflow_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '工作流编码',
  `version_no` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '版本号',
  `version_label` varchar(256) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '版本标签',
  `description` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '说明',
  `nodes_json` longtext COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '全节点 Prompt JSON',
  `status` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PUBLISHED' COMMENT '状态',
  `current_flag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否当前生效',
  `publisher` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '发布人',
  `published_at` timestamp NULL DEFAULT NULL COMMENT '发布时间',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ca_ver` (`workflow_code`,`version_no`),
  KEY `idx_ca_ver_current` (`workflow_code`,`current_flag`)
) ENGINE=InnoDB AUTO_INCREMENT=30 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='案情分析 Prompt 已发布版本（整包镜像）';

CREATE TABLE IF NOT EXISTS `legal_rag` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '名称',
  `description` text COLLATE utf8mb4_unicode_ci COMMENT '说明',
  `icon` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '图标',
  `embedding_model_id` bigint NOT NULL COMMENT '向量模型 ID',
  `rerank_model_id` bigint DEFAULT NULL COMMENT '重排模型 ID',
  `search_engine_instance_id` bigint DEFAULT NULL COMMENT '搜索引擎实例 ID',
  `vector_store_instance_id` bigint DEFAULT NULL COMMENT '向量库实例 ID',
  `search_engine_enable` tinyint(1) DEFAULT '0' COMMENT '是否启用搜索引擎',
  `delimiter` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT '\n\n' COMMENT '切分分隔符',
  `rag_enhancement` text COLLATE utf8mb4_unicode_ci COMMENT 'RAG 增强配置',
  `config` text COLLATE utf8mb4_unicode_ci COMMENT '配置文本',
  `dedup_strategy` tinyint(1) NOT NULL DEFAULT '2' COMMENT '去重策略',
  `dedup_action` tinyint(1) NOT NULL DEFAULT '0' COMMENT '去重动作',
  `upload_confirm` tinyint(1) NOT NULL DEFAULT '1' COMMENT '上传是否需确认',
  `category` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '分类',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RAG 知识库';

CREATE TABLE IF NOT EXISTS `legal_rag_chunk` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `rag_id` bigint NOT NULL COMMENT '知识库 ID',
  `document_id` bigint NOT NULL COMMENT 'RAG 文档 ID',
  `paragraph_index` int DEFAULT NULL COMMENT '段落序号',
  `chunk_index` int DEFAULT NULL COMMENT '切片序号',
  `content` mediumtext COLLATE utf8mb4_unicode_ci COMMENT '正文',
  `token_count` int DEFAULT NULL COMMENT 'token 数',
  `vector_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '向量库文档 ID',
  `content_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内容哈希',
  `body_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '正文哈希',
  `metadata` text COLLATE utf8mb4_unicode_ci COMMENT '元数据',
  `page_number` int DEFAULT NULL COMMENT '页码',
  `page_number_estimated` int DEFAULT NULL COMMENT '估计页码',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_rag_chunk_rag` (`rag_id`),
  KEY `idx_rag_chunk_document` (`document_id`),
  KEY `idx_chunk_rag_hash` (`rag_id`,`content_hash`),
  KEY `idx_legal_rag_chunk_vector_id` (`vector_id`)
) ENGINE=InnoDB AUTO_INCREMENT=1323 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RAG 切片（含向量 ID）';

CREATE TABLE IF NOT EXISTS `legal_rag_document` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `rag_id` bigint NOT NULL COMMENT '知识库 ID',
  `name` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '名称',
  `file_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '文件类型',
  `source_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '来源类型',
  `source_path` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '来源路径',
  `storage_path` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '存储路径',
  `storage_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT 'LOCAL' COMMENT '存储类型',
  `file_size` bigint DEFAULT '0' COMMENT '文件大小（字节）',
  `content` mediumtext COLLATE utf8mb4_unicode_ci COMMENT '正文',
  `status` tinyint(1) DEFAULT '0' COMMENT '状态',
  `error_msg` text COLLATE utf8mb4_unicode_ci COMMENT '错误信息',
  `chunk_count` int DEFAULT '0' COMMENT '切片数',
  `content_hash` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内容哈希',
  `resource_id` bigint DEFAULT NULL COMMENT '资源 ID',
  `process_status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT '处理状态',
  `progress` int NOT NULL DEFAULT '0' COMMENT '进度百分比',
  `doc_category` tinyint DEFAULT NULL COMMENT '文档类别',
  `chunk_strategy` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '切片策略',
  `chunk_max_tokens` int DEFAULT NULL COMMENT '切片最大 token',
  `chunk_overlap` int DEFAULT NULL COMMENT '切片重叠 token',
  `strategy_source` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '策略来源',
  `create_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_dt` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_rag_doc_rag` (`rag_id`),
  KEY `idx_rag_content_hash` (`rag_id`,`content_hash`),
  KEY `idx_rag_name` (`rag_id`,`name`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RAG 文档';

CREATE TABLE IF NOT EXISTS `contract_issue_rule` (
  `rule_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `catalog_version` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `contract_type` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `issue_type` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL,
  `applicability_predicate` json NOT NULL,
  `required_evidence` json NOT NULL,
  `authority_refs` json NOT NULL,
  `conclusion_guard` json NOT NULL,
  `rule_version` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL,
  `enabled` tinyint NOT NULL,
  PRIMARY KEY (`rule_id`,`catalog_version`),
  KEY `idx_rule_release` (`catalog_version`,`enabled`,`issue_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
