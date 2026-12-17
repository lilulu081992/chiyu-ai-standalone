package com.chiyu.auth;

/**
 * 权限点常量。
 * <p>
 * 权限点与角色的映射存在 sys_role_permission 表中，新增角色或调整授权只需改数据，
 * 不用改代码。常量集中在此，便于编译期检查拼写、避免前后端字符串对不齐。
 */
public final class Perm {

    /** 查看商户列表与详情 */
    public static final String MERCHANT_VIEW = "merchant:view";
    /** 开通商户、续费、停用、调整门店数上限 */
    public static final String MERCHANT_MANAGE = "merchant:manage";

    /** 查看门店信息 */
    public static final String STORE_VIEW = "store:view";
    /** 新增门店、改门店资料与号码 */
    public static final String STORE_MANAGE = "store:manage";
    /** 门店管理菜单（平台专属，统一维护全部门店） */
    public static final String STORE_ADMIN = "store:admin";

    /** 查看账号 */
    public static final String ACCOUNT_VIEW = "account:view";
    /** 开通账号、重置密码、停用账号 */
    public static final String ACCOUNT_MANAGE = "account:manage";

    /** 查看来电与预约 */
    public static final String CALL_VIEW = "call:view";
    /** 查看日报 */
    public static final String REPORT_VIEW = "report:view";
    /** 查看用量与账单 */
    public static final String USAGE_VIEW = "usage:view";
    /**
     * 平台 AI 用量菜单：跨门店的 AI 通话分钟、超量与预计账单。
     * <p>
     * 必须单独一个权限点，不能借用 {@link #MERCHANT_VIEW}：前端菜单可见性 =
     * 有该权限点 <b>且</b> 后端下发了 path 相同的菜单项，而 merchant:view 的 path 是
     * merchants，借用的结果是菜单永远命中不了路径、页面谁都打不开。
     */
    public static final String AIUSAGE_VIEW = "aiusage:view";
    /**
     * 本门店的呼叫转移开关与健康检查。
     * <p>
     * 这个权限点会授予商户管理员：转移开关作用域是 {@code TenantContext.require()}，
     * 只能动自己门店，属于"店长自己就能操作"的日常动作。
     */
    public static final String OPS_CONTROL = "ops:control";

    /**
     * 平台级运维：熔断恢复、熔断演练、全平台转移状态对账。
     * <p>
     * 这三个动作的作用域是<b>全部门店</b>（{@code tenantMapper.selectList(null)}），
     * 误用会让全平台诊所的电话打不进 AI。因此必须与 {@link #OPS_CONTROL} 分开授权，
     * 只授予 {@code PLATFORM_ADMIN}，商户角色一律没有。
     */
    public static final String OPS_PLATFORM = "ops:platform";

    /** 查看本地知识库 */
    public static final String KB_VIEW = "kb:view";
    /** 维护知识库（新增/编辑/停用/批量导入） */
    public static final String KB_MANAGE = "kb:manage";

    // ---- v10 营销活动 ----
    /** 查看本租户的营销活动、领取记录与发放统计 */
    public static final String MARKETING_VIEW = "marketing:view";
    /** 新建/编辑活动、上下线（租户管理员专属） */
    public static final String MARKETING_MANAGE = "marketing:manage";

    // ---- v12 患者小程序（增长包） ----
    /** 小程序设置菜单 */
    public static final String MINIAPP_VIEW = "miniapp:view";
    /** 生成门店小程序码等配置动作 */
    public static final String MINIAPP_MANAGE = "miniapp:manage";

    /** 查看角色与权限点 */
    public static final String ROLE_VIEW = "role:view";
    /** 调整角色授权 */
    public static final String ROLE_MANAGE = "role:manage";

    /** 查看菜单配置 */
    public static final String MENU_VIEW = "menu:view";
    /** 维护菜单配置 */
    public static final String MENU_MANAGE = "menu:manage";

    /** 查看操作审计日志 */
    public static final String AUDIT_VIEW = "audit:view";

    // ---- v8 使用反馈 ----
    /** 查看使用反馈（商户看本店，平台看全部） */
    public static final String FEEDBACK_VIEW = "feedback:view";
    /** 提交使用反馈 */
    public static final String FEEDBACK_SUBMIT = "feedback:submit";
    /** 回复与处理反馈（平台专属） */
    public static final String FEEDBACK_MANAGE = "feedback:manage";

    // ---- v6 门诊诊疗闭环 ----
    /** 今日工作（候诊队列 + 当日 KPI） */
    public static final String CLINIC_WORKBENCH_VIEW = "clinic:workbench";
    /** 患者档案查看 / 维护（建档、编辑、合并、回收站） */
    public static final String CLINIC_PATIENT_VIEW = "clinic:patient:view";
    public static final String CLINIC_PATIENT_MANAGE = "clinic:patient:manage";
    /** 电子病历查看 / 维护（写病历、定稿、作废） */
    public static final String CLINIC_RECORD_VIEW = "clinic:record:view";
    public static final String CLINIC_RECORD_MANAGE = "clinic:record:manage";
    /** 收费查看 / 维护（开单、收款、退费、作废） */
    public static final String CLINIC_BILL_VIEW = "clinic:bill:view";
    public static final String CLINIC_BILL_MANAGE = "clinic:bill:manage";
    /** 治疗计划查看 / 维护（多阶段方案、分期收款核销） */
    public static final String CLINIC_PLAN_VIEW = "clinic:plan:view";
    public static final String CLINIC_PLAN_MANAGE = "clinic:plan:manage";
    /** 处置单查看 / 维护（开单、完成、收费、作废） */
    public static final String CLINIC_TREATMENT_VIEW = "clinic:treatment:view";
    public static final String CLINIC_TREATMENT_MANAGE = "clinic:treatment:manage";
    /** 分诊叫号查看 / 叫号与接诊操作 */
    public static final String CLINIC_TRIAGE_VIEW = "clinic:triage:view";
    public static final String CLINIC_TRIAGE_MANAGE = "clinic:triage:manage";
    /** 会员等级查看 / 规则维护 */
    public static final String CLINIC_MEMBER_VIEW = "clinic:member:view";
    public static final String CLINIC_MEMBER_MANAGE = "clinic:member:manage";

    // ---- v7 门诊运营增强 ----
    /** 预约排班日历与预约列表 */
    public static final String OPS_SCHEDULE_VIEW = "ops:schedule:view";
    /** 维护排班、改约、取消与状态流转 */
    public static final String OPS_SCHEDULE_MANAGE = "ops:schedule:manage";
    /** 回访任务、规则与来电弹屏 */
    public static final String OPS_FOLLOWUP_VIEW = "ops:followup:view";
    /** 完成回访、维护规则 */
    public static final String OPS_FOLLOWUP_MANAGE = "ops:followup:manage";
    /** 日结、经营报表与欠费 */
    public static final String OPS_FINANCE_VIEW = "ops:finance:view";
    /** 预交款充值与余额支付 */
    public static final String OPS_FINANCE_MANAGE = "ops:finance:manage";
    /** 耗材库存与预警 */
    public static final String OPS_INVENTORY_VIEW = "ops:inventory:view";
    /** 入库、领用、盘点与档案维护 */
    public static final String OPS_INVENTORY_MANAGE = "ops:inventory:manage";

    /** v22 口腔专科检查 */
    public static final String CLINIC_ORAL_EXAM_VIEW = "clinic:oralexam:view";
    /** 新增口腔检查 */
    public static final String CLINIC_ORAL_EXAM_MANAGE = "clinic:oralexam:manage";
    /** 知情同意书模板与签署记录 */
    public static final String CLINIC_CONSENT_VIEW = "clinic:consent:view";
    /** 新建模板、签署与作废 */
    public static final String CLINIC_CONSENT_MANAGE = "clinic:consent:manage";

    // ---- v41 椅位、排班模板与牙周指标 ----
    /**
     * 椅位（牙椅）字典维护、椅位视图。
     * <p>
     * 与 {@link #OPS_SCHEDULE_MANAGE} 分开，是为了让「只能看排班、不能改椅位字典」的
     * 角色（如部分连锁的店助）能正常查看椅位视图而不获得字典维护权。
     */
    public static final String OPS_SCHEDULE_CHAIR = "ops:schedule:chair";
    /** 周期性排班模板的保存与批量生成 */
    public static final String OPS_SCHEDULE_TEMPLATE = "ops:schedule:template";
    /** 牙周专科指标（袋深/松动度/出血/附着丧失/根分叉）录入 */
    public static final String CLINIC_ORAL_EXAM_PERIO = "clinic:oralexam:perio";

    // ---- v38 语音助手 ----
    /** 语音助手菜单、热词查看与联想 */
    public static final String VOICE_VIEW = "clinic:voice:view";
    /** 热词维护、批量导入与命中上报 */
    public static final String VOICE_MANAGE = "clinic:voice:manage";

    // ---- v37 价目与模板 ----
    /** 价目与模板菜单、价目/组合/打印模板查看 */
    public static final String TEMPLATE_VIEW = "clinic:template:view";
    /** 价目、收费组合与打印模板维护 */
    public static final String TEMPLATE_MANAGE = "clinic:template:manage";

    // ---- v36 考勤排班 ----
    /** 考勤排班菜单、排班与考勤查看 */
    public static final String ATTENDANCE_VIEW = "clinic:attendance:view";
    /** 员工维护、排班、打卡与补录 */
    public static final String ATTENDANCE_MANAGE = "clinic:attendance:manage";

    // ---- v35 咨询与转介 ----
    /** 咨询与转介菜单、会话与转介查看 */
    public static final String CONSULT_VIEW = "clinic:consult:view";
    /** 接待、回复、转化建档、转介推进与奖励重试 */
    public static final String CONSULT_MANAGE = "clinic:consult:manage";

    // ---- v34 备份中心 ----
    /** 备份中心菜单与备份记录查看、下载 */
    public static final String BACKUP_VIEW = "clinic:backup:view";
    /** 执行备份、还原、删除备份、修改备份配置 */
    public static final String BACKUP_MANAGE = "clinic:backup:manage";

    // ---- v33 消息触达 ----
    /** 消息触达菜单与发送记录查看 */
    public static final String MESSAGE_VIEW = "clinic:message:view";
    /** 维护模板、发送与重发、标记已读 */
    public static final String MESSAGE_MANAGE = "clinic:message:manage";

    // ---- v32 感控与设备 ----
    /** 感控与设备菜单：设备台账、消毒、医废查看 */
    public static final String INFECTION_VIEW = "clinic:infection:view";
    /** 登记设备、维护、消毒灭菌与医废 */
    public static final String INFECTION_MANAGE = "clinic:infection:manage";

    // ---- v31 技工加工 / 义齿追踪 ----
    /** 技工加工菜单与加工单查看 */
    public static final String DENTURE_VIEW = "clinic:denture:view";
    /** 新建加工单、推进状态、维护加工厂与预设 */
    public static final String DENTURE_MANAGE = "clinic:denture:manage";

    // ---- v30 影像中心 ----
    /** 影像中心菜单与阅片查看 */
    public static final String IMAGING_VIEW = "imaging:view";
    /** 上传影像、维护标注、书写/定稿报告 */
    public static final String IMAGING_MANAGE = "imaging:manage";
    /**
     * v46 影像 AI 训练集导出。
     * <p>
     * 单独授权而不复用 {@link #IMAGING_MANAGE}：导出的快照会被带出门店，
     * 属于「数据出域」动作，默认只授予平台管理员与门店管理员。
     */
    public static final String CLINIC_IMAGING_AI_EXPORT = "clinic:imaging:ai:export";

    // ---- v23 AI 报表助理 ----
    /** 右上角 AI 助理入口（各指标另按 finance/report/inventory 权限二次校验） */
    public static final String ASSISTANT_VIEW = "assistant:view";
    /** v24 AI 助理的患者/病历自然语言检索。敏感度高，默认只授予医生与管理员 */
    public static final String ASSISTANT_SEARCH = "assistant:search";
    /** v25 配置门店自带大模型 Key。只授予门店管理员，普通员工不可见 */
    public static final String ASSISTANT_CONFIG = "assistant:config";

    private Perm() {
    }
}
