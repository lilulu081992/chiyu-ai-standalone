package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.ToothCodes;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.RecordCommand;
import com.chiyu.dto.ClinicCommands.RecordToothCommand;
import com.chiyu.dto.ImportCommands.ImportResult;
import com.chiyu.dto.ImportCommands.PatientImportRow;
import com.chiyu.dto.ImportCommands.RecordImportRow;
import com.chiyu.dto.ImportCommands.RowError;
import com.chiyu.repository.ClinicPatientMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 患者档案 / 电子病历批量导入。
 * <p>
 * 三条原则：
 * <ol>
 *   <li><b>先校验后写入</b>：dryRun 只跑校验不落库，前端先把「哪几行会失败」摆给运营看，
 *       确认后才真正导入，避免一次脏数据进库再逐条改；</li>
 *   <li><b>逐行隔离</b>：一行失败不影响其余行，复用现有 create 的校验（手机号、牙位、
 *       病历号生成），不另造一套规则；</li>
 *   <li><b>不猜患者</b>：病历导入按手机号/姓名匹配已有档案，匹配不到直接报错，
 *       绝不自动建档 —— 自动建档会让同一个人出现两份档案，后续合并成本极高。</li>
 * </ol>
 * 门店隔离由租户插件自动追加 tenant_id，patientMapper.selectList 与 selectCount 都天然带条件。
 */
@Service
public class ClinicImportService {

    private static final int MAX_ROWS = 200;
    private static final int MAX_ERRORS = 50;
    private static final int MAX_TEETH = 52;
    private static final Pattern PHONE = Pattern.compile("^1[3-9]\\d{9}$");
    private static final Set<String> SEX = Set.of("男", "女", "未知", "M", "F", "MALE", "FEMALE");

    private final ClinicPatientService patientService;
    private final MedicalRecordService recordService;
    private final ClinicPatientMapper patientMapper;

    public ClinicImportService(ClinicPatientService patientService,
                               MedicalRecordService recordService,
                               ClinicPatientMapper patientMapper) {
        this.patientService = patientService;
        this.recordService = recordService;
        this.patientMapper = patientMapper;
    }

    public ImportResult importPatients(List<PatientImportRow> rows, boolean dryRun) {
        requireRows(rows);
        List<RowError> errors = new ArrayList<>();
        int ok = 0;
        int skipped = 0;
        for (int i = 0; i < rows.size(); i++) {
            PatientImportRow row = rows.get(i);
            try {
                PatientCommand cmd = validatePatient(row);
                if (!dryRun) {
                    patientService.create(cmd);
                }
                ok++;
            } catch (BizException e) {
                skipped++;
                addError(errors, i + 1, patientLabel(row), e.getMessage());
            } catch (RuntimeException e) {
                skipped++;
                addError(errors, i + 1, patientLabel(row), "写入失败，请重试或联系管理员");
            }
        }
        return new ImportResult(rows.size(), ok, skipped, dryRun, errors);
    }

    public ImportResult importRecords(List<RecordImportRow> rows, boolean dryRun) {
        requireRows(rows);
        List<RowError> errors = new ArrayList<>();
        int ok = 0;
        int skipped = 0;
        for (int i = 0; i < rows.size(); i++) {
            RecordImportRow row = rows.get(i);
            try {
                RecordCommand cmd = validateRecord(row);
                if (!dryRun) {
                    recordService.create(cmd);
                }
                ok++;
            } catch (BizException e) {
                skipped++;
                addError(errors, i + 1, recordLabel(row), e.getMessage());
            } catch (RuntimeException e) {
                skipped++;
                addError(errors, i + 1, recordLabel(row), "写入失败，请重试或联系管理员");
            }
        }
        return new ImportResult(rows.size(), ok, skipped, dryRun, errors);
    }

    private static void requireRows(List<?> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new BizException(400, "导入内容为空");
        }
        if (rows.size() > MAX_ROWS) {
            throw new BizException(400, "单次最多导入 " + MAX_ROWS + " 行，请分批导入");
        }
    }

    private PatientCommand validatePatient(PatientImportRow row) {
        if (row == null) {
            throw new BizException(400, "空行");
        }
        String name = trim(row.name());
        if (name == null) {
            throw new BizException(400, "姓名不能为空");
        }
        if (name.length() > 64) {
            throw new BizException(400, "姓名不能超过 64 字");
        }
        String phone = trim(row.phone());
        if (phone != null && !PHONE.matcher(phone).matches()) {
            throw new BizException(400, "手机号格式不正确（应为 11 位大陆手机号）：" + phone);
        }
        LocalDate birthday = parseDate(row.birthday(), "出生日期");
        String sex = normalizeSex(row.sex());
        // 手机号是门店内事实上的唯一标识，重复导入会造成一人两档，直接跳过而不是覆盖
        if (phone != null) {
            long exists = patientMapper.selectCount(new LambdaQueryWrapper<ClinicPatient>()
                    .eq(ClinicPatient::getPhone, phone)
                    .eq(ClinicPatient::getDeleted, 0));
            if (exists > 0) {
                throw new BizException(400, "手机号 " + phone + " 已有档案，已跳过（不会覆盖已有资料）");
            }
        }
        String source = trim(row.source());
        return new PatientCommand(null, name, phone, sex, birthday, null, null,
                trim(row.allergyHistory()), null, trim(row.pastHistory()),
                source == null ? "批量导入" : source, null,
                trim(row.tags()), null, trim(row.remark()));
    }

    private RecordCommand validateRecord(RecordImportRow row) {
        if (row == null) {
            throw new BizException(400, "空行");
        }
        ClinicPatient patient = resolvePatient(row.patientPhone(), row.patientName());
        LocalDate visitDate = parseDate(row.visitDate(), "就诊日期");
        if (visitDate != null && visitDate.isAfter(LocalDate.now())) {
            throw new BizException(400, "就诊日期不能是未来日期");
        }
        return new RecordCommand(
                patient.getId(), null, visitDate, null,
                trim(row.doctorName()), trim(row.chiefComplaint()),
                trim(row.presentIllness()), trim(row.oralExam()),
                trim(row.diagnosis()), trim(row.treatment()), trim(row.advice()),
                List.of(), parseTeeth(row.toothCodes()));
    }

    /** 病历必须挂到已存在的档案上；手机号优先，姓名只作辅助校验，绝不用姓名猜人。 */
    private ClinicPatient resolvePatient(String rawPhone, String rawName) {
        String phone = trim(rawPhone);
        String name = trim(rawName);
        if (phone == null && name == null) {
            throw new BizException(400, "患者手机或姓名至少填一个，用于匹配已有档案");
        }
        if (phone != null && !PHONE.matcher(phone).matches()) {
            throw new BizException(400, "患者手机号格式不正确：" + phone);
        }
        LambdaQueryWrapper<ClinicPatient> w = new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getDeleted, 0);
        if (phone != null) {
            w.eq(ClinicPatient::getPhone, phone);
        } else {
            w.eq(ClinicPatient::getName, name);
        }
        w.last("LIMIT 20");
        List<ClinicPatient> hits = patientMapper.selectList(w);
        if (hits.isEmpty()) {
            throw new BizException(404, "找不到患者档案（"
                    + (phone != null ? "手机 " + phone : "姓名 " + name) + "），请先导入患者档案");
        }
        if (phone != null && name != null) {
            List<ClinicPatient> matched = hits.stream().filter(p -> name.equals(p.getName())).toList();
            if (matched.isEmpty()) {
                throw new BizException(400, "手机号对应档案的姓名是「" + hits.get(0).getName()
                        + "」，与导入行「" + name + "」不一致，请核对");
            }
            hits = matched;
        }
        if (hits.size() > 1) {
            throw new BizException(400, "匹配到 " + hits.size() + " 个同名档案，请补手机号精确定位");
        }
        return hits.get(0);
    }

    private static List<RecordToothCommand> parseTeeth(String raw) {
        String text = trim(raw);
        if (text == null) {
            return List.of();
        }
        List<RecordToothCommand> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String part : text.split("[,，;；\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            // 复用病历/治疗计划共用的 FDI 校验，非法牙位直接让这一行失败
            String code = ToothCodes.normalizeOrNull(part);
            if (code != null && seen.add(code)) {
                out.add(new RecordToothCommand(code, null, null));
            }
        }
        if (out.size() > MAX_TEETH) {
            throw new BizException(400, "单份病历最多标记 " + MAX_TEETH + " 个牙位");
        }
        return out;
    }

    private static LocalDate parseDate(String raw, String label) {
        String text = trim(raw);
        if (text == null) {
            return null;
        }
        String normalized = text.replace('/', '-').replace('.', '-');
        try {
            return LocalDate.parse(normalized);
        } catch (Exception e) {
            throw new BizException(400, label + "应为 yyyy-MM-dd，实际「" + text + "」");
        }
    }

    private static String normalizeSex(String raw) {
        String text = trim(raw);
        if (text == null) {
            return null;
        }
        String upper = text.toUpperCase(Locale.ROOT);
        if (!SEX.contains(text) && !SEX.contains(upper)) {
            throw new BizException(400, "性别只能是 男 / 女 / 未知，实际「" + text + "」");
        }
        if (upper.equals("M") || upper.equals("MALE")) {
            return "男";
        }
        if (upper.equals("F") || upper.equals("FEMALE")) {
            return "女";
        }
        return text;
    }

    private static void addError(List<RowError> errors, int row, String name, String message) {
        if (errors.size() < MAX_ERRORS) {
            errors.add(new RowError(row, name, message));
        }
    }

    private static String patientLabel(PatientImportRow row) {
        String name = row == null ? null : trim(row.name());
        return name == null ? "(未填姓名)" : name;
    }

    private static String recordLabel(RecordImportRow row) {
        if (row == null) {
            return "(未填患者)";
        }
        String name = trim(row.patientName());
        if (name == null) {
            name = trim(row.patientPhone());
        }
        return name == null ? "(未填患者)" : name;
    }

    private static String trim(String s) {
        return ClinicSupport.trimToNull(s);
    }
}
