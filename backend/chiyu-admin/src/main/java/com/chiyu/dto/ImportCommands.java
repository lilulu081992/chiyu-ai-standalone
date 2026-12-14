package com.chiyu.dto;

import java.util.List;

/**
 * 患者档案 / 电子病历批量导入的写入命令与结果。
 * <p>
 * 行字段一律用 String：CSV 里的日期、数字、空串都不该让 Jackson 在反序列化阶段
 * 就抛 400（那样整批都看不到逐行结果）。解析与校验放在 Service 里逐行做，
 * 哪一行错就只报错哪一行。
 */
public final class ImportCommands {

    private ImportCommands() {
    }

    /** 患者档案一行：姓名,手机,性别,出生日期,来源,过敏史,既往史,标签,备注 */
    public record PatientImportRow(
            String name, String phone, String sex, String birthday, String source,
            String allergyHistory, String pastHistory, String tags, String remark) {
    }

    /** 电子病历一行：患者手机,患者姓名,就诊日期,医生,主诉,诊断,处置,医嘱,现病史,口腔检查,牙位 */
    public record RecordImportRow(
            String patientPhone, String patientName, String visitDate, String doctorName,
            String chiefComplaint, String diagnosis, String treatment, String advice,
            String presentIllness, String oralExam, String toothCodes) {
    }

    /** 逐行错误：row 从 1 开始，对应表格里的第几行（不含表头） */
    public record RowError(int row, String name, String message) {
    }

    /**
     * dryRun=true 只校验不写库，created 表示「校验通过、可导入」的行数。
     * errors 只返回前 50 条，避免一次导入几千行时响应体过大。
     */
    public record ImportResult(int total, int created, int skipped, boolean dryRun,
                               List<RowError> errors) {
    }
}
