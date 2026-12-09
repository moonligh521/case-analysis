package com.moonligh.caseanalysis.infra.ocr;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 附件 OCR / 材料识别（Paddle AI Studio 或 DashScope 多模态）。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.ocr")
public class OcrProperties {

    /**
     * 是否启用 VL OCR。生产 yml 关闭后 P01 仅抽 PDF/文本原生文字。
     */
    private boolean enabled = true;
    /** dashscope | paddle | paddleocr | aistudio */
    private String provider = "dashscope";
    /** DashScope 多模态名，或 Paddle 模型名如 PaddleOCR-VL-1.6 */
    private String model = "deepseek-v4-flash-0731";
    /** DashScope 兜底模型；provider=paddle 时主失败可回退到该多模态（需百炼 key） */
    private String fallbackModel = "deepseek-v4-flash-0731";

    /** AI Studio / PaddleOCR 官方异步 API */
    private Paddle paddle = new Paddle();

    @Data
    public static class Paddle {
        /** 优先环境变量 AISTUDIO_ACCESS_TOKEN / PADDLEOCR_MCP_AISTUDIO_ACCESS_TOKEN */
        private String accessToken = "";
        private String jobUrl = "https://paddleocr.aistudio-app.com/api/v2/ocr/jobs";
        private int pollIntervalMs = 5000;
        private int pollTimeoutSeconds = 1800;
        private int requestTimeoutSeconds = 120;
        /** 单次任务页数上限（官方建议 ≤100） */
        private int maxPagesPerJob = 100;
        /** Paddle 模型名；勿与 DashScope 的 qwen 共用根 model */
        private String model = "PaddleOCR-VL-1.6";
        /** 服务端方向分类（扫描页旋转校正） */
        private boolean useDocOrientationClassify = true;
        private boolean useDocUnwarping = false;
        private boolean useChartRecognition = false;
        private boolean useSealRecognition = true;
        private boolean useLayoutDetection = true;
    }

    /**
     * TABLE 页优先 Paddle。默认关：证据 OCR 统一走 DashScope qwen3.8-max。
     */
    private boolean tablePaddlePreferEnabled = false;
    /** TABLE 且竖版画布：本地先顺时针 90° 再 OCR */
    private boolean tableLocalRotateEnabled = true;

    /** 材料整理（诉讼要点归纳）。默认关：证据只落识别原文。 */
    private boolean organizeEnabled = false;
    /** 确认原文上下文整理模型；与 OCR 解耦，默认 flash（A/B 可改）。 */
    private String organizeModel = "deepseek-v4-flash-0731";
    /**
     * 确认稿在该阈值内一次性整理；超过才走分块 + 合并。
     * 阈值需兼顾模型时延：过大单次调用易在 DashScope 上超时（实测 ~2 万字 >180s）。
     */
    private int organizeMaxInputChars = 8000;
    /** 单次关键信息提取调用上限；应明显小于总预算，避免一块独占。 */
    private int organizeTimeoutSeconds = 60;
    /** 单个确认附件从领取到终态的总时间预算（到点必须终态；配合整案 30 分钟硬阻断）。 */
    private int organizeTotalTimeoutSeconds = 240;

    /** 超阈启用分批整理 */
    private boolean organizeBatchEnabled = true;
    private int organizeBatchPageThreshold = 25;
    private int organizeBatchSize = 12;
    private int organizeBatchMaxChars = 4500;
    /**
     * 送入模型的确认稿候选窗总字符预算。合同高效总结靠候选窗，而非全文扫读。
     */
    private int organizeCandidateMaxChars = 9000;
    /** 单附件内候选窗并发。 */
    private int organizeChunkParallelism = 2;
    /**
     * 附件级整理槽位数（公平信号量）。默认 3：多附件并行；峰值约 slots×chunkParallelism，
     * 须低于主链路 DashScope maxConnPerDest（8）。
     */
    private int organizeAttachmentParallelism = 3;
    private int organizeMergeTimeoutSeconds = 60;
    /**
     * 候选窗上限。合同类高效总结默认少量高价值窗，而不是扫完全部分块。
     * ≤0 表示不限制。
     */
    private int organizeMaxChunks = 3;
    private boolean organizeCriticalTokenGuard = true;
    /** 需要分批时默认异步，上传先返回 PENDING */
    private boolean organizeAsyncEnabled = true;
    /**
     * 模型返回非合法 JSON 时，是否再打一次短超时「只修格式」调用。
     * 不回退旧 MD 整理；失败仍走候选窗/启发式。
     */
    private boolean organizeRepairEnabled = true;
    /** JSON 修复单次调用上限（秒），应明显小于 organize-timeout-seconds。 */
    private int organizeRepairTimeoutSeconds = 20;
    /** 薄卡门禁：过薄要素卡强制启发式回填 / Sync 确认稿摘要回退。 */
    private boolean organizeThinCardGuardEnabled = true;
    /** 紧凑要素卡最短可用字符（低于则视为薄卡）。 */
    private int organizeThinCardMinChars = 80;
    /** Sync 空壳卡回退时确认稿主题摘要上限。 */
    private int syncConfirmedExcerptMaxChars = 4000;

    /** 证据上传：PDF/图片识别默认异步，先回 OCR_PENDING + 页进度 */
    private boolean recognizeAsyncEnabled = true;
    /** OCR 进行中进度元数据合并落库间隔；最终状态始终立即落库。 */
    private long recognizeProgressPersistIntervalMs = 1000L;
    /** 版面感知：OCR 前启发式打标并切换 Prompt（P1，不切块） */
    private boolean layoutAwareEnabled = true;
    /** 同文件专名变体提示（只提示不改名） */
    private boolean nameConsistencyHintEnabled = true;

    /** P2：MIXED/可切分页启用分区 OCR */
    private boolean regionOcrEnabled = true;
    /**
     * E1：无 VL 框时，启发式 MIXED/UNKNOWN/低置信也尝试分区（仍受残缺整页回退保护）。
     */
    /** 无 VL 框时是否对 MIXED/UNKNOWN 启发式分区。默认关：分区失败会再整页 OCR，36 页合同会被拖到数分钟。 */
    private boolean regionOcrHeuristicEnabled = false;
    private int maxRegionsPerPage = 4;
    private boolean regionFallbackWholePage = true;
    /** 异常页预览图上传 MinIO 并返回预签名 URL */
    private boolean pagePreviewUploadEnabled = true;
    private int pagePreviewUrlExpireSeconds = 86400;

    /** E1.5：Office/纯文本是否走统一 RecognitionResult（关则回退扁平抽字） */
    private boolean officeRecognitionEnabled = true;
    private boolean wordEmbeddedImageOcrEnabled = true;
    private int wordSectionMaxChars = 2500;
    /** Word 正文节重叠（语义承接） */
    private int wordSectionOverlapChars = 320;
    private int maxExcelSheets = 30;
    private int excelFullRows = 200;
    private int excelHeadRows = 80;
    private int excelTailRows = 20;
    /** 中间按重要性保留的行数（催款/金额等） */
    private int excelMidKeepRows = 40;
    /** 每 Sheet 最多扫描的有效行（防超大表拖垮） */
    private int excelMaxScanRows = 5000;
    private int excelMaxCellChars = 200;
    /** 行重要性评分 highMinChars */
    private int excelImportanceMinChars = 40;
    /** xlsx 优先 SAX 流式解析（大文件不建 XSSFWorkbook） */
    private boolean excelStreamEnabled = true;
    /** 超过该字节仍尝试流式；DOM 回退仅用于流式失败 */
    private long excelDomFallbackMaxBytes = 8L * 1024 * 1024;
    private int plainSectionChars = 3000;
    /** txt/md 切节重叠（语义承接） */
    private int plainSectionOverlapChars = 360;
    /** PDF 纯文字页超长切窗 */
    private int pdfTextSectionChars = 3000;
    /** PDF 文字窗重叠 */
    private int pdfTextSectionOverlapChars = 360;
    private boolean plainTryGbkFallback = true;

    /** E3：材料 chunk */
    private boolean chunkIndexEnabled = true;
    private int chunkSizeChars = 800;
    private int chunkOverlapChars = 120;
    private int chunkRetrieveTopK = 4;
    private int chunkAppendMaxChars = 2400;

    /** E4-A：业务自动消费 TABLE/FORM 元素 */
    private boolean elementConsumeEnabled = true;
    private int elementAppendMaxChars = 2000;

    /**
     * 同 contentHash 复用识别结果。
     * 开发可关（便于反复测算法）；<strong>生产必须建议开启</strong>：MySQL 为识别结果 Source of Truth，
     * JVM AttachmentRecord 仅为会话态；多实例/重启后靠 hash 回填 recognition。
     * 键为 pipelineVersion + hash + provider/model/prompt/layout；改算法必须 bump recognize-pipeline-version。
     */
    private boolean recognizeCacheEnabled = true;
    /**
     * 识别缓存固定 TTL（天），按文档 {@code updatedAt} 过期；默认 30。
     * {@code <=0} 表示不建 TTL 索引（永不过期，仅靠指纹失效）。
     */
    private int recognizeCacheTtlDays = 30;
    /**
     * OCR 目标：尽量完整识别文件全部可见文字（非摘要）。
     * 算法管线版本；改切块/缝合/元素/版面策略等须 bump。
     * 缓存键另含 provider/model/prompt/layout（见 {@code RecognitionFingerprint}）。
     */
    private String recognizePipelineVersion = "v2-e22-qwen38-only";
    /** Prompt 包/策略版本（OCR_* 模板大改时 bump） */
    private String recognizePromptVersion = "ocr-prompt-v3";
    /** 版面/分区策略版本（layout 规则大改时 bump） */
    private String layoutVersion = "layout-strat-v5";
    private String rendererVersion = "pdfbox-v1";
    private String preprocessVersion = "adaptive-v1";
    private String tableModelVersion = "none";
    private String sealModelVersion = "paddle-default";
    private String legalRuleVersion = "legal-rule-v1";
    private String confidenceVersion = "confidence-v1";
    private String routingPolicyVersion = "routing-v2";
    private String reconcileVersion = "block-align-v1";
    /** 单份文件允许二读的页比例上限，防止成本失控。 */
    private double secondReadMaxRatio = 1.0;
    /**
     * 是否将 OCR 差异生成面向前端的人工复核任务。
     * 默认关闭：二读和差异记录仅供后台质量保障，不打断用户操作。
     */
    private boolean reviewTaskEnabled = false;

    /** 多实例：Attachment 元数据落 MySQL（不含完整 recognition） */
    private boolean attachmentMetaStoreEnabled = true;
    /** 轻量 Material 资产（contentHash 身份） */
    private boolean materialAssetEnabled = true;
    /** P2 之上：合同条/判决段窄语义规则 */
    private boolean semanticCaseRulesEnabled = true;

    /** digest 页界衔接（跨页/跨节摘要不断档） */
    private boolean digestOverlapEnabled = true;
    private int digestPageOverlapChars = 320;

    /** P3：难页 VL 版面预检（成本较高，默认关；heuristic 置信不足时才调用） */
    private boolean layoutVlEnabled = false;
    private double layoutMinConfidence = 0.55;
    /** heuristic | heuristic_then_vl | off */
    private String layoutAnalyzeMode = "heuristic_then_vl";
    /** TABLE 策略 OCR 后保守断行粘合；可关以便对照 */
    private boolean tableOcrPostprocessEnabled = true;

    /** digest 按 layoutKind 差异化摘要长度 */
    private boolean digestLayoutQuotaEnabled = true;
    private int digestTableSummaryChars = 220;
    private int digestChatSummaryChars = 140;
    private int digestFormSummaryChars = 180;
    private int digestPhotoSummaryChars = 100;

    /** 同时进行的识别 Job 上限（多文件上传后按序排队，默认 1=一次只解析一份） */
    private int maxConcurrentRecognizeJobs = 1;
    /** 排队等待上限：按单附件满载 100MB/500 页冷 OCR（约 35 分钟）定，不按整案均摊 */
    private int recognizeQueueWaitSeconds = 2100;

    private boolean digestPriorityEnabled = true;
    private int digestHighScoreThreshold = 40;
    private int digestMidScoreThreshold = 20;
    private int digestL1SummaryChars = 280;
    private int digestL2SummaryChars = 200;
    private int digestL3LineMaxChars = 48;

    /** 单文件最多识别页数（产品约 500；超限截断并标记 TRUNCATED） */
    private int maxPdfPages = 500;
    private int pageParallelism = 12;

    /** 单页识别超时；超时按 UNREADABLE 处理，避免单页长尾拖住整份文件 */
    private int pageOcrTimeoutSeconds = 180;
    /** 超时后对优先页做一次轻量重试 */
    private boolean pageOcrTimeoutRetryEnabled = true;
    private int pageOcrTimeoutRetrySeconds = 25;
    /** true：仅封面/末页/签章等高优先页才重试 */
    private boolean pageOcrTimeoutRetryPriorityOnly = true;
    /** 定点条带补刀（主体残缺顶栏 / 签章缺日期底栏） */
    private boolean targetedBandOcrEnabled = true;
    private int targetedBandOcrMaxPerFile = 2;
    private double targetedBandTopFraction = 0.32;
    private double targetedBandBottomFromFraction = 0.55;
    private int minGoodPageChars = 40;
    private int minThinPageChars = 8;
    private int unreadableMinChars = 8;
    private int pageSummaryMaxChars = 200;
    private int digestMaxChars = 12000;
    private float renderDpi = 144f;
    private String tessdataPath = "";
    private String language = "";
}
