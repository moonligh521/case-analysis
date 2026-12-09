package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 三阶段状态机执行器（对齐流程图绿框：①同步 → ②梳理 → ③争议焦点）。
 * <p>前端点哪步跑哪步；本类负责查表执行，并在编排层配合前置门禁（人确认产物齐全）。
 */
@Component
public class CaseAnalysisStageRunner {

    private final Map<CaseAnalysisStepEnum, CaseAnalysisStage> stages;

    public CaseAnalysisStageRunner(List<CaseAnalysisStage> stageList) {
        Map<CaseAnalysisStepEnum, CaseAnalysisStage> map = new EnumMap<>(CaseAnalysisStepEnum.class);
        for (CaseAnalysisStage stage : stageList) {
            if (stage.step() == null || stage.step() == CaseAnalysisStepEnum.RESULT) {
                continue;
            }
            map.put(stage.step(), stage);
        }
        this.stages = Map.copyOf(map);
    }

    /** 执行指定状态机步骤（SYNC / ORGANIZE / DISPUTE） */
    public void run(CaseAnalysisStepEnum step, CaseAnalysisContext ctx) {
        if (step == null) {
            throw new IllegalArgumentException("步骤不能为空");
        }
        CaseAnalysisStage stage = stages.get(step);
        if (stage == null) {
            throw new IllegalArgumentException("未注册阶段：" + step);
        }
        assertPrerequisite(step, ctx == null ? null : ctx.getDoc());
        stage.run(ctx);
    }

    /**
     * 状态机门禁：下一步必须已具备上一步确认产物。
     * <ul>
     *   <li>ORGANIZE ← 需要 sync</li>
     *   <li>DISPUTE ← 需要 organize（含案由）</li>
     * </ul>
     */
    public static void assertPrerequisite(CaseAnalysisStepEnum step, CaseAnalysisSessionDocument doc) {
        if (step == null || doc == null) {
            return;
        }
        if (step == CaseAnalysisStepEnum.ORGANIZE) {
            if (doc.getSync() == null) {
                throw new IllegalArgumentException("请先完成同步案情并确认");
            }
        } else if (step == CaseAnalysisStepEnum.DISPUTE) {
            if (doc.getOrganize() == null) {
                throw new IllegalArgumentException("请先完成案情梳理并确认");
            }
            if (!StringUtils.hasText(doc.getOrganize().getCauseOfAction())
                    && !StringUtils.hasText(doc.getOrganize().getCauseCode())) {
                throw new IllegalArgumentException("案情梳理结果缺少案由，请确认后再生成争议焦点");
            }
            var admission = doc.getAdmissionDecision() != null
                    ? doc.getAdmissionDecision()
                    : doc.getOrganize().getAdmissionDecision();
            if (admission != null && !admission.isCanRunFullPipeline()) {
                throw new IllegalStateException("ADMISSION_BLOCKED: 案情诊断未准入，不可进入争议焦点");
            }
            if (Boolean.FALSE.equals(doc.getOrganize().getCanRunDownstream())) {
                throw new IllegalStateException("P03_NOT_READY: 案情梳理未放行下游，不可进入争议焦点");
            }
        }
    }
}
