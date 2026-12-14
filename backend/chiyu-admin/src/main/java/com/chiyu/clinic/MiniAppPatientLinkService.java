package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MarketingClaim;
import com.chiyu.domain.Patient;
import com.chiyu.dto.MiniAppPatientView;
import com.chiyu.points.PointsService;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.MarketingClaimMapper;
import com.chiyu.repository.PatientMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 门诊患者档案与小程序用户的关联。
 * <p>
 * 小程序患者是全局身份（patient 表），门诊档案按门店隔离（clinic_patient 表），
 * 二者通过 {@code patient_id} 关联。只有存在这层关联，积分和代金券才能在收费时使用。
 * 同一门店内一个小程序用户只能关联一个有效档案，避免权益被多份档案重复使用。
 */
@Service
public class MiniAppPatientLinkService {

    private static final int SEARCH_LIMIT = 20;

    private final ClinicPatientMapper clinicPatientMapper;
    private final PatientMapper patientMapper;
    private final MarketingClaimMapper claimMapper;
    private final PointsService pointsService;

    public MiniAppPatientLinkService(ClinicPatientMapper clinicPatientMapper,
                                     PatientMapper patientMapper,
                                     MarketingClaimMapper claimMapper,
                                     PointsService pointsService) {
        this.clinicPatientMapper = clinicPatientMapper;
        this.patientMapper = patientMapper;
        this.claimMapper = claimMapper;
        this.pointsService = pointsService;
    }

    /** 当前档案已关联的小程序身份；未关联返回 null。 */
    public MiniAppPatientView linked(Long clinicPatientId) {
        Long tenantId = TenantContext.require();
        ClinicPatient clinicPatient = requireClinicPatient(clinicPatientId, tenantId);
        return clinicPatient.getPatientId() == null ? null : toView(clinicPatient.getPatientId(), tenantId, clinicPatientId);
    }

    /** 按手机号（可含 * 的脱敏值）、昵称或 ID 搜索小程序用户。 */
    public List<MiniAppPatientView> search(String keyword) {
        Long tenantId = TenantContext.require();
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.length() < 2) {
            throw new BizException(400, "请输入至少 2 个字符的手机号或昵称");
        }
        LambdaQueryWrapper<Patient> query = new LambdaQueryWrapper<Patient>()
                .eq(Patient::getStatus, 1);
        if (kw.matches("\\d{11}")) {
            query.and(w -> w.eq(Patient::getPhone, kw)
                    .or().eq(Patient::getPhoneMasked, mask(kw)));
        } else if (kw.contains("*")) {
            query.eq(Patient::getPhoneMasked, kw);
        } else if (kw.matches("\\d+")) {
            query.and(w -> w.eq(Patient::getId, Long.valueOf(kw))
                    .or().like(Patient::getPhoneMasked, kw)
                    .or().like(Patient::getPhone, kw));
        } else {
            query.like(Patient::getNickname, kw);
        }
        query.orderByDesc(Patient::getLastLoginAt).last("LIMIT " + SEARCH_LIMIT);
        List<MiniAppPatientView> result = patientMapper.selectList(query).stream()
                .map(p -> toView(p.getId(), tenantId, null))
                .toList();
        if (!result.isEmpty()) {
            return result;
        }
        // 兜底：患者领活动时填的手机号只落在 marketing_claim 上，可能与其微信绑定手机号不同，
        // 甚至患者压根没绑手机号。此时按领取记录的脱敏手机号反查小程序身份，
        // 否则店员用档案手机号会搜不到人，权益也就永远用不了。
        if (!kw.matches("\\d{11}")) {
            return result;
        }
        List<MarketingClaim> claims = claimMapper.selectList(new LambdaQueryWrapper<MarketingClaim>()
                .eq(MarketingClaim::getPhoneMasked, mask(kw))
                .isNotNull(MarketingClaim::getPatientId)
                .last("LIMIT " + SEARCH_LIMIT));
        Set<Long> ids = new LinkedHashSet<>();
        claims.forEach(c -> {
            if (c.getPatientId() != null) {
                ids.add(c.getPatientId());
            }
        });
        if (ids.isEmpty()) {
            return result;
        }
        return patientMapper.selectBatchIds(ids).stream()
                .filter(p -> p.getStatus() == null || p.getStatus() == 1)
                .map(p -> toView(p.getId(), tenantId, null))
                .toList();
    }

    /**
     * 校验某个小程序用户能否绑定到本店档案。
     * 建档（一次性写入）与详情里手工绑定共用同一套规则，避免两处校验漂移。
     */
    public Patient assertBindable(Long tenantId, Long patientId, Long excludeClinicPatientId) {
        Patient patient = patientId == null ? null : patientMapper.selectById(patientId);
        if (patient == null || (patient.getStatus() != null && patient.getStatus() == 0)) {
            throw new BizException(404, "小程序用户不存在或已停用");
        }
        ClinicPatient other = clinicPatientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getTenantId, tenantId)
                .eq(ClinicPatient::getPatientId, patientId)
                .ne(excludeClinicPatientId != null, ClinicPatient::getId, excludeClinicPatientId)
                .eq(ClinicPatient::getDeleted, 0)
                .last("LIMIT 1"));
        if (other != null) {
            throw new BizException(400, "该小程序用户已关联档案「" + other.getName() + "」");
        }
        return patient;
    }

    @Transactional
    public MiniAppPatientView bind(Long clinicPatientId, Long patientId) {
        Long tenantId = TenantContext.require();
        ClinicPatient clinicPatient = requireClinicPatient(clinicPatientId, tenantId);
        Patient patient = assertBindable(tenantId, patientId, clinicPatientId);
        LambdaUpdateWrapper<ClinicPatient> update = new LambdaUpdateWrapper<ClinicPatient>()
                .eq(ClinicPatient::getId, clinicPatientId)
                .set(ClinicPatient::getPatientId, patientId);
        // 档案手机号为空时，用小程序登录手机号补全，后台档案即可直接看到并用于检索
        if (isBlank(clinicPatient.getPhone()) && !isBlank(patient.getPhone())) {
            update.set(ClinicPatient::getPhone, patient.getPhone())
                    .set(ClinicPatient::getPhoneMasked, patient.getPhoneMasked());
        }
        clinicPatientMapper.update(null, update);
        return toView(patientId, tenantId, clinicPatientId);
    }

    @Transactional
    public void unbind(Long clinicPatientId) {
        Long tenantId = TenantContext.require();
        requireClinicPatient(clinicPatientId, tenantId);
        clinicPatientMapper.update(null, new LambdaUpdateWrapper<ClinicPatient>()
                .eq(ClinicPatient::getId, clinicPatientId)
                .set(ClinicPatient::getPatientId, null));
    }

    private MiniAppPatientView toView(Long patientId, Long tenantId, Long linkedClinicPatientId) {
        Patient patient = patientMapper.selectById(patientId);
        if (patient == null) {
            return null;
        }
        ClinicPatient bound = linkedClinicPatientId != null
                ? clinicPatientMapper.selectById(linkedClinicPatientId)
                : clinicPatientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                        .eq(ClinicPatient::getTenantId, tenantId)
                        .eq(ClinicPatient::getPatientId, patientId)
                        .eq(ClinicPatient::getDeleted, 0)
                        .last("LIMIT 1"));
        return new MiniAppPatientView(patient.getId(), patient.getNickname(), patient.getPhoneMasked(),
                patient.getPhone(), patient.getAvatarUrl(), patient.getStatus(), patient.getLastLoginAt(),
                pointsService.balance(tenantId, patientId),
                bound == null ? null : bound.getId(),
                bound == null ? null : bound.getName());
    }

    private ClinicPatient requireClinicPatient(Long clinicPatientId, Long tenantId) {
        ClinicPatient patient = clinicPatientId == null ? null : clinicPatientMapper.selectById(clinicPatientId);
        if (patient == null || !tenantId.equals(patient.getTenantId())
                || (patient.getDeleted() != null && patient.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return patient;
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
