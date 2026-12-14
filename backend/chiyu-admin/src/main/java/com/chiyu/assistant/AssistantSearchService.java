package com.chiyu.assistant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.dto.AssistantCommands.SearchHit;
import com.chiyu.dto.AssistantCommands.SearchResult;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.MedicalRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 助理的检索通道（v24）。
 * <p>
 * <b>门店限制是硬约束</b>，三道防线：
 * <ol>
 *   <li>{@link TenantLineInnerInterceptor} 对所有带 tenant_id 的表自动追加条件；</li>
 *   <li>本服务每条查询显式 {@code .eq(tenantId, TenantContext.require())} 双保险；</li>
 *   <li>作用域 scope 只从登录态推导（{@link DataScopeResolver}），不接受任何前端入参；
 *       OWN 时患者必须在该医生名下有就诊/病历记录才可见。</li>
 * </ol>
 * 检索关键词只用于固定查询方法的 like 条件，绝不拼 SQL、绝不回灌大模型。
 */
@Service
public class AssistantSearchService {

    private static final int MAX_HITS = 20;

    private final ClinicPatientMapper patientMapper;
    private final MedicalRecordMapper recordMapper;
    private final DataScopeResolver scopeResolver;

    public AssistantSearchService(ClinicPatientMapper patientMapper,
                                  MedicalRecordMapper recordMapper,
                                  DataScopeResolver scopeResolver) {
        this.patientMapper = patientMapper;
        this.recordMapper = recordMapper;
        this.scopeResolver = scopeResolver;
    }

    /** 查患者档案。keyword 匹配姓名 / 病历号 / 掩码手机 / 档案号。只读事务，禁止任何写入 */
    @Transactional(readOnly = true)
    public SearchResult searchPatient(String keyword, String scopeLabel) {
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.isBlank()) {
            throw new BizException(400, "请告诉我要找的患者姓名或关键词");
        }
        QueryScope scope = scopeResolver.resolve();
        Long tenantId = TenantContext.require();

        // 第一、二道防线：显式 tenant_id + OWN 医生范围
        LambdaQueryWrapper<ClinicPatient> q = new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getTenantId, tenantId)
                .eq(ClinicPatient::getDeleted, 0)
                .and(w -> w.like(ClinicPatient::getName, kw)
                        .or().like(ClinicPatient::getChartNo, kw)
                        .or().like(ClinicPatient::getPhoneMasked, kw));

        List<ClinicPatient> candidates = patientMapper.selectList(q);
        if (scope.isOwn()) {
            // 医生只能看到自己名下有病历/就诊的患者
            Set<Long> ownPatientIds = ownPatientIds(scope.doctorId(), tenantId);
            candidates = candidates.stream()
                    .filter(p -> ownPatientIds.contains(p.getId()))
                    .toList();
        }

        List<SearchHit> hits = new ArrayList<>();
        for (ClinicPatient p : candidates) {
            String lastVisit = lastVisitDate(p.getId(), tenantId);
            hits.add(new SearchHit(
                    p.getId(), p.getChartNo(), p.getName(),
                    p.getPhoneMasked() == null ? p.getPhone() : p.getPhoneMasked(),
                    p.getSource(), lastVisit,
                    "标签：" + nullToDash(p.getTags()) + "；分组：" + nullToDash(p.getPatientGroup())));
            if (hits.size() >= MAX_HITS) {
                break;
            }
        }
        String caliber = "在本门店患者档案中按姓名/档案号/掩码手机匹配"
                + (scope.isOwn() ? "，且仅本人接诊过的患者" : "，本店全量")
                + "；最多返回 " + MAX_HITS + " 条";
        return new SearchResult("PATIENT", kw, hits, hits.size(), caliber,
                scope.scope(), LocalDateTime.now());
    }

    /** 查病历：按主诉 / 诊断 / 处置 / 病历号 / 患者姓名关键词。只读事务，禁止任何写入 */
    @Transactional(readOnly = true)
    public SearchResult searchRecord(String keyword, String scopeLabel) {
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.isBlank()) {
            throw new BizException(400, "请告诉我要找的病历关键词");
        }
        QueryScope scope = scopeResolver.resolve();
        Long tenantId = TenantContext.require();

        // 先按姓名找到患者 ID（同样受 scope 约束）
        Set<Long> patientIdsByName = new HashSet<>();
        LambdaQueryWrapper<ClinicPatient> pq = new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getTenantId, tenantId)
                .eq(ClinicPatient::getDeleted, 0)
                .like(ClinicPatient::getName, kw);
        for (ClinicPatient p : patientMapper.selectList(pq)) {
            patientIdsByName.add(p.getId());
        }

        LambdaQueryWrapper<MedicalRecord> rq = new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getTenantId, tenantId)
                .ne(MedicalRecord::getStatus, "VOID")
                .and(w -> w.like(MedicalRecord::getRecordNo, kw)
                        .or().like(MedicalRecord::getChiefComplaint, kw)
                        .or().like(MedicalRecord::getDiagnosis, kw)
                        .or().like(MedicalRecord::getTreatment, kw)
                        .or().in(!patientIdsByName.isEmpty(), MedicalRecord::getClinicPatientId, patientIdsByName));
        if (scope.isOwn()) {
            rq.eq(MedicalRecord::getDoctorId, scope.doctorId());
        }
        rq.orderByDesc(MedicalRecord::getVisitDate);

        List<MedicalRecord> records = recordMapper.selectList(rq);
        Map<Long, String> patientNames = patientNames(patientIdsFromRecords(records), tenantId);

        List<SearchHit> hits = new ArrayList<>();
        for (MedicalRecord rec : records) {
            Long pid = rec.getClinicPatientId();
            String summary = joinNonBlank("诊断：" + nullToDash(rec.getDiagnosis()),
                    "主诉：" + nullToDash(rec.getChiefComplaint()));
            hits.add(new SearchHit(
                    pid, rec.getRecordNo(),
                    patientNames.getOrDefault(pid, "患者#" + pid),
                    null, rec.getStatus(),
                    rec.getVisitDate() == null ? null : rec.getVisitDate().toString(),
                    summary));
            if (hits.size() >= MAX_HITS) {
                break;
            }
        }
        String caliber = "在本门店病历中按病历号/主诉/诊断/处置及患者姓名匹配，排除已作废病历"
                + (scope.isOwn() ? "，且仅本人接诊病历" : "，本店全量")
                + "；最多返回 " + MAX_HITS + " 条";
        return new SearchResult("RECORD", kw, hits, hits.size(), caliber,
                scope.scope(), LocalDateTime.now());
    }

    private Set<Long> ownPatientIds(Long doctorId, Long tenantId) {
        Set<Long> ids = new HashSet<>();
        for (MedicalRecord rec : recordMapper.selectList(new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getTenantId, tenantId)
                .eq(MedicalRecord::getDoctorId, doctorId)
                .select(MedicalRecord::getClinicPatientId))) {
            if (rec.getClinicPatientId() != null) {
                ids.add(rec.getClinicPatientId());
            }
        }
        return ids;
    }

    private String lastVisitDate(Long patientId, Long tenantId) {
        List<MedicalRecord> recs = recordMapper.selectList(new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getTenantId, tenantId)
                .eq(MedicalRecord::getClinicPatientId, patientId)
                .orderByDesc(MedicalRecord::getVisitDate)
                .last("LIMIT 1"));
        return recs.isEmpty() || recs.get(0).getVisitDate() == null
                ? null : recs.get(0).getVisitDate().toString();
    }

    private Map<Long, String> patientNames(Set<Long> ids, Long tenantId) {
        Map<Long, String> names = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        for (ClinicPatient p : patientMapper.selectList(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getTenantId, tenantId)
                .in(ClinicPatient::getId, ids))) {
            names.put(p.getId(), p.getName());
        }
        return names;
    }

    private Set<Long> patientIdsFromRecords(List<MedicalRecord> records) {
        Set<Long> ids = new HashSet<>();
        for (MedicalRecord r : records) {
            if (r.getClinicPatientId() != null) {
                ids.add(r.getClinicPatientId());
            }
        }
        return ids;
    }

    private static String joinNonBlank(String a, String b) {
        return a + "；" + b;
    }

    private static String nullToDash(String s) {
        return s == null || s.isBlank() ? "—" : s;
    }
}
