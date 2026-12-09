CREATE TABLE legal_ai_execution_run (
  run_id VARCHAR(64) NOT NULL PRIMARY KEY,
  trace_id VARCHAR(64) NOT NULL,
  parent_run_id VARCHAR(64),
  tenant_id VARCHAR(64) NOT NULL,
  owner_id VARCHAR(64),
  aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id VARCHAR(64) NOT NULL,
  stage_code VARCHAR(64),
  release_bundle_id VARCHAR(64),
  status VARCHAR(32) NOT NULL,
  deadline_at TIMESTAMP,
  started_at TIMESTAMP,
  finished_at TIMESTAMP,
  attempt_no INT NOT NULL DEFAULT 1,
  error_code VARCHAR(64),
  error_message VARCHAR(500),
  metrics_json CLOB,
  idempotency_key VARCHAR(191),
  observation_status VARCHAR(32),
  create_dt TIMESTAMP,
  update_dt TIMESTAMP
);
CREATE UNIQUE INDEX uk_ai_exec_run_idem ON legal_ai_execution_run(tenant_id, aggregate_type, idempotency_key);

CREATE TABLE legal_ai_execution_span (
  span_id VARCHAR(64) NOT NULL PRIMARY KEY,
  run_id VARCHAR(64) NOT NULL,
  parent_span_id VARCHAR(64),
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id VARCHAR(64) NOT NULL,
  stage_code VARCHAR(64) NOT NULL,
  sequence_no INT NOT NULL DEFAULT 0,
  status VARCHAR(32) NOT NULL,
  provider VARCHAR(64),
  model VARCHAR(128),
  attempt_no INT NOT NULL DEFAULT 1,
  cache_hit INT NOT NULL DEFAULT 0,
  input_digest VARCHAR(64),
  output_digest VARCHAR(64),
  error_code VARCHAR(64),
  started_at TIMESTAMP NOT NULL,
  finished_at TIMESTAMP,
  create_dt TIMESTAMP
);

CREATE TABLE legal_ai_execution_artifact (
  artifact_id VARCHAR(64) NOT NULL PRIMARY KEY,
  run_id VARCHAR(64) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id VARCHAR(64) NOT NULL,
  artifact_type VARCHAR(64) NOT NULL,
  classification VARCHAR(32) NOT NULL,
  object_ref VARCHAR(256),
  content_hash VARCHAR(64) NOT NULL,
  schema_version VARCHAR(64),
  producer_run_id VARCHAR(64),
  create_dt TIMESTAMP
);

CREATE TABLE legal_ai_prompt_manifest (
  run_id VARCHAR(64) NOT NULL PRIMARY KEY,
  manifest_hash VARCHAR(64) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id VARCHAR(64) NOT NULL,
  release_bundle_id VARCHAR(64),
  component_versions_json CLOB,
  schema_hash VARCHAR(64),
  tool_policy_hash VARCHAR(64),
  create_dt TIMESTAMP
);

CREATE TABLE legal_ai_quality_finding (
  finding_id VARCHAR(64) NOT NULL PRIMARY KEY,
  run_id VARCHAR(64) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id VARCHAR(64) NOT NULL,
  rule_id VARCHAR(64) NOT NULL,
  rule_version VARCHAR(64),
  severity VARCHAR(16) NOT NULL,
  evidence_ref VARCHAR(128),
  repair_target VARCHAR(64),
  detail_json CLOB,
  create_dt TIMESTAMP
);

CREATE TABLE legal_ai_evaluation_run (
  evaluation_id VARCHAR(64) NOT NULL PRIMARY KEY,
  run_id VARCHAR(64),
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id VARCHAR(64),
  capability_code VARCHAR(64),
  stage_code VARCHAR(64),
  document_type_code VARCHAR(64),
  release_bundle_id VARCHAR(64),
  suite_code VARCHAR(64) NOT NULL,
  case_id VARCHAR(64),
  scorecard_code VARCHAR(64),
  score_json CLOB,
  status VARCHAR(32) NOT NULL,
  create_dt TIMESTAMP
);

CREATE TABLE legal_ai_review_task (
  task_id VARCHAR(64) NOT NULL PRIMARY KEY,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id VARCHAR(64) NOT NULL,
  run_id VARCHAR(64),
  decision_type VARCHAR(32) NOT NULL,
  object_ref VARCHAR(256),
  object_hash VARCHAR(64),
  status VARCHAR(32) NOT NULL,
  assignee VARCHAR(64),
  create_dt TIMESTAMP
);

CREATE TABLE legal_ai_review_decision (
  decision_id VARCHAR(64) NOT NULL PRIMARY KEY,
  task_id VARCHAR(64) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32) NOT NULL,
  aggregate_id VARCHAR(64) NOT NULL,
  run_id VARCHAR(64),
  decision_type VARCHAR(32) NOT NULL,
  decision VARCHAR(32) NOT NULL,
  reviewer VARCHAR(64) NOT NULL,
  reason VARCHAR(500),
  object_hash VARCHAR(64),
  create_dt TIMESTAMP
);

CREATE TABLE legal_ai_release_bundle (
  bundle_id VARCHAR(64) NOT NULL PRIMARY KEY,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32),
  aggregate_id VARCHAR(64),
  capability_code VARCHAR(64) NOT NULL,
  bundle_hash VARCHAR(64) NOT NULL,
  version VARCHAR(64),
  status VARCHAR(32) NOT NULL,
  components_json CLOB,
  evaluation_report_ref VARCHAR(256),
  evaluation_report_hash VARCHAR(64),
  effective_at TIMESTAMP,
  create_dt TIMESTAMP,
  update_dt TIMESTAMP
);

CREATE TABLE legal_ai_release_approval (
  approval_id VARCHAR(64) NOT NULL PRIMARY KEY,
  bundle_id VARCHAR(64) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32),
  aggregate_id VARCHAR(64),
  decision VARCHAR(32) NOT NULL,
  reviewer VARCHAR(64) NOT NULL,
  reason VARCHAR(500),
  report_hash VARCHAR(64),
  create_dt TIMESTAMP
);

CREATE TABLE legal_ai_rollout_rule (
  rule_id VARCHAR(64) NOT NULL PRIMARY KEY,
  bundle_id VARCHAR(64) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32),
  aggregate_id VARCHAR(64),
  capability_code VARCHAR(64) NOT NULL,
  percent INT,
  whitelist_json CLOB,
  status VARCHAR(32) NOT NULL,
  create_dt TIMESTAMP,
  update_dt TIMESTAMP
);

CREATE TABLE legal_ai_release_incident (
  incident_id VARCHAR(64) NOT NULL PRIMARY KEY,
  bundle_id VARCHAR(64) NOT NULL,
  tenant_id VARCHAR(64) NOT NULL,
  aggregate_type VARCHAR(32),
  aggregate_id VARCHAR(64),
  capability_code VARCHAR(64) NOT NULL,
  metric_code VARCHAR(64) NOT NULL,
  threshold_json CLOB,
  status VARCHAR(32) NOT NULL,
  reason VARCHAR(500),
  create_dt TIMESTAMP
);
