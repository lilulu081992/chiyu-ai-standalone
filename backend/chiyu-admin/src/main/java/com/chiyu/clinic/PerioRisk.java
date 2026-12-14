package com.chiyu.clinic;

import com.chiyu.domain.OralExamFinding;

/**
 * 牙周风险指数计算（v41）。
 * <p>
 * <b>为什么要有这套口径</b>：牙周病历的价值不在于「记了几个数字」，而在于能否一眼看出
 * 「这颗牙风险高不高、要不要优先处理」。风险指数就是把散落的袋深、出血、松动度
 * 收敛成一个 0–100 的可排序指标。
 * <p>
 * <b>口径（公开、可复核，不做黑箱）</b>：
 * <table border="1">
 *   <tr><th>指标</th><th>取值</th><th>分值</th></tr>
 *   <tr><td rowspan="3">探诊深度 PD (mm)</td><td>≥ 6</td><td>40</td></tr>
 *   <tr><td>4–5</td><td>30</td></tr>
 *   <tr><td>1–3</td><td>10</td></tr>
 *   <tr><td>探诊出血 BOP</td><td>有</td><td>15</td></tr>
 *   <tr><td rowspan="3">松动度</td><td>III 度</td><td>25</td></tr>
 *   <tr><td>II 度</td><td>18</td></tr>
 *   <tr><td>I 度</td><td>10</td></tr>
 *   <tr><td rowspan="3">附着丧失 CAL (mm)</td><td>≥ 5</td><td>20</td></tr>
 *   <tr><td>3–4</td><td>12</td></tr>
 *   <tr><td>1–2</td><td>5</td></tr>
 *   <tr><td rowspan="2">根分叉病变</td><td>II–III 度</td><td>15</td></tr>
 *   <tr><td>I 度</td><td>5</td></tr>
 * </table>
 * 分项相加后封顶 100。分级：≥60 高危、30–59 中危、&lt;30 低危。
 * <p>
 * 该指数<b>只做提示</b>，不作为诊断结论，也不替代医生的临床判断；
 * 界面上必须与原始指标并列展示，避免「只看分数不看牙」。
 */
public final class PerioRisk {

    public static final String LEVEL_HIGH = "高危";
    public static final String LEVEL_MID = "中危";
    public static final String LEVEL_LOW = "低危";

    private PerioRisk() {
    }

    /**
     * 计算单颗牙的风险分。
     *
     * @return 0–100；若五项指标全为空则返回 {@code null}（没有录入就不该显示分数）
     */
    public static Integer score(Integer pocketDepth, Integer mobility, Integer bleeding,
                                Integer attachmentLoss, Integer furcation) {
        if (pocketDepth == null && mobility == null && bleeding == null
                && attachmentLoss == null && furcation == null) {
            return null;
        }
        int total = 0;
        total += pocketScore(pocketDepth);
        total += bleeding != null && bleeding == 1 ? 15 : 0;
        total += mobilityScore(mobility);
        total += attachmentScore(attachmentLoss);
        total += furcationScore(furcation);
        return Math.min(100, total);
    }

    /** 按风险分给出等级；分数为空时返回 null，前端显示「—」而不是「低危」 */
    public static String level(Integer score) {
        if (score == null) {
            return null;
        }
        if (score >= 60) {
            return LEVEL_HIGH;
        }
        return score >= 30 ? LEVEL_MID : LEVEL_LOW;
    }

    /** 计算并回填到实体的只读字段（不落库） */
    public static OralExamFinding apply(OralExamFinding finding) {
        if (finding == null) {
            return null;
        }
        finding.setPerioRisk(score(finding.getPocketDepth(), finding.getMobility(),
                finding.getBleeding(), finding.getAttachmentLoss(), finding.getFurcation()));
        return finding;
    }

    private static int pocketScore(Integer depth) {
        if (depth == null || depth <= 0) {
            return 0;
        }
        if (depth >= 6) {
            return 40;
        }
        return depth >= 4 ? 30 : 10;
    }

    private static int mobilityScore(Integer mobility) {
        if (mobility == null || mobility <= 0) {
            return 0;
        }
        return switch (mobility) {
            case 1 -> 10;
            case 2 -> 18;
            default -> 25;
        };
    }

    private static int attachmentScore(Integer loss) {
        if (loss == null || loss <= 0) {
            return 0;
        }
        if (loss >= 5) {
            return 20;
        }
        return loss >= 3 ? 12 : 5;
    }

    private static int furcationScore(Integer furcation) {
        if (furcation == null || furcation <= 0) {
            return 0;
        }
        return furcation >= 2 ? 15 : 5;
    }
}
