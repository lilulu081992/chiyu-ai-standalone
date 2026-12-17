package com.chiyu.patient;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.auth.JwtService;
import com.chiyu.common.BizException;
import com.chiyu.domain.Patient;
import com.chiyu.dto.PatientRequests;
import com.chiyu.dto.PatientViews;
import com.chiyu.miniapp.WechatMiniProgramClient;
import com.chiyu.points.PointsService;
import com.chiyu.repository.PatientMapper;
import com.chiyu.share.ShareService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

/**
 * 患者身份服务：微信登录、手机号绑定、资料读取。
 * <p>
 * 与员工账号体系刻意分开：患者不进入 sys_user，不参与门店权限模型，
 * 签发令牌时 userType=PATIENT，只能访问 {@code /api/v1/public/patient/**}。
 */
@Service
public class PatientService {

    private static final Logger log = LoggerFactory.getLogger(PatientService.class);
    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");
    private static final String PATIENT_TYPE = "PATIENT";

    private final PatientMapper patientMapper;
    private final JwtService jwtService;
    private final WechatMiniProgramClient wechat;
    private final PointsService pointsService;
    private final ShareService shareService;

    public PatientService(PatientMapper patientMapper, JwtService jwtService,
                          WechatMiniProgramClient wechat, PointsService pointsService,
                          ShareService shareService) {
        this.patientMapper = patientMapper;
        this.jwtService = jwtService;
        this.wechat = wechat;
        this.pointsService = pointsService;
        this.shareService = shareService;
    }

    /** H5 预览登录标识：客户端传此 code 时用固定演示 openid，不调用微信接口（R4-11/L-08） */
    public static final String PREVIEW_CODE = "PREVIEW-H5";
    private static final String PREVIEW_OPENID = "preview-h5-demo";

    public PatientViews.LoginResult login(PatientRequests.Login req) {
        if (req == null || req.code() == null || req.code().isBlank()) {
            throw new BizException(40001, "缺少微信登录凭证");
        }
        // H5 预览环境没有微信 code，用固定 openid 签发正常 PATIENT 令牌，
        // 走完整真实接口链路（me/stores/slots/book），但身份是独立演示患者，不碰真实微信用户。
        WechatMiniProgramClient.Session session = PREVIEW_CODE.equals(req.code().trim())
                ? new WechatMiniProgramClient.Session(PREVIEW_OPENID, null)
                : wechat.code2session(req.code());

        Patient patient = patientMapper.selectOne(new LambdaQueryWrapper<Patient>()
                .eq(Patient::getOpenId, session.openId()));

        LocalDateTime now = LocalDateTime.now();
        boolean firstLogin = patient == null;
        if (patient == null) {
            patient = new Patient();
            patient.setOpenId(session.openId());
            patient.setUnionId(session.unionId());
            patient.setNickname(trimTo(req.nickname(), "微信用户", 64));
            patient.setAvatarUrl(trimTo(req.avatarUrl(), null, 512));
            patient.setStatus(1);
            patient.setLastLoginAt(now);
            patient.setCreatedAt(now);
            patient.setUpdatedAt(now);
            patientMapper.insert(patient);
            log.info("新患者登录，patientId={}", patient.getId());
        } else {
            if (patient.getStatus() != null && patient.getStatus() == 0) {
                throw new BizException(40111, "账号已停用，请联系门店");
            }
            LambdaUpdateWrapper<Patient> update = new LambdaUpdateWrapper<Patient>()
                    .eq(Patient::getId, patient.getId())
                    .set(Patient::getLastLoginAt, now)
                    .set(Patient::getUpdatedAt, now);
            if (session.unionId() != null && patient.getUnionId() == null) {
                update.set(Patient::getUnionId, session.unionId());
            }
            if (req.nickname() != null && !req.nickname().isBlank()) {
                update.set(Patient::getNickname, trimTo(req.nickname(), "微信用户", 64));
            }
            if (req.avatarUrl() != null && !req.avatarUrl().isBlank()) {
                update.set(Patient::getAvatarUrl, trimTo(req.avatarUrl(), null, 512));
            }
            patientMapper.update(null, update);
        }

        // 只有首次注册的好友才触发分享奖励：老用户换码扫码不会反复刷分。
        // 奖励发放失败只记日志，绝不阻断登录。
        if (firstLogin && req.ref() != null && !req.ref().isBlank()) {
            try {
                shareService.rewardOnInvite(req.ref(), patient.getId());
            } catch (Exception e) {
                log.warn("分享奖励发放失败，ref={} invitee={}：{}", req.ref(), patient.getId(), e.getMessage());
            }
        }

        String token = jwtService.issue(patient.getId(), "wx:" + patient.getId(), PATIENT_TYPE);
        return new PatientViews.LoginResult(token, jwtService.ttlSeconds(), profile(patient));
    }

    /**
     * 绑定手机号。明文供后台关联档案使用，对外仍只展示脱敏值。
     */
    public PatientViews.Profile bindPhone(Long patientId, PatientRequests.BindPhone req) {
        Patient patient = require(patientId);
        String phone;
        if (req != null && req.code() != null && !req.code().isBlank()) {
            phone = wechat.getPhoneNumber(req.code());
        } else if (req != null && req.phone() != null) {
            phone = req.phone().trim().replaceAll("[\\s-]", "");
        } else {
            throw new BizException("请授权手机号或填写手机号");
        }
        if (!PHONE.matcher(phone).matches()) {
            throw new BizException("手机号格式不正确");
        }

        patientMapper.update(null, new LambdaUpdateWrapper<Patient>()
                .eq(Patient::getId, patient.getId())
                .set(Patient::getPhone, phone)
                .set(Patient::getPhoneMasked, mask(phone))
                .set(Patient::getUpdatedAt, LocalDateTime.now()));
        patient.setPhone(phone);
        patient.setPhoneMasked(mask(phone));
        log.info("患者 {} 完成手机号绑定", patientId);
        return profile(patient);
    }

    public Patient require(Long patientId) {
        Patient patient = patientId == null ? null : patientMapper.selectById(patientId);
        if (patient == null || (patient.getStatus() != null && patient.getStatus() == 0)) {
            throw new BizException(40101, "登录已失效，请重新登录");
        }
        return patient;
    }

    public PatientViews.Profile profile(Long patientId) {
        return profile(require(patientId));
    }

    private PatientViews.Profile profile(Patient p) {
        int total = 0;
        try {
            total = pointsService.balancesOf(p.getId()).stream()
                    .mapToInt(row -> row.getBalance() == null ? 0 : row.getBalance())
                    .sum();
        } catch (Exception e) {
            log.warn("读取患者 {} 积分合计失败：{}", p.getId(), e.getMessage());
        }
        return new PatientViews.Profile(p.getId(), p.getNickname(), p.getAvatarUrl(),
                p.getPhoneMasked(), p.getPhoneMasked() != null && !p.getPhoneMasked().isBlank(), total);
    }

    /** 只保留前 3 位与后 4 位，与预约表口径一致 */
    public static String mask(String phone) {
        if (phone == null || phone.length() < 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    private String trimTo(String value, String fallback, int max) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String v = value.trim();
        return v.length() <= max ? v : v.substring(0, max);
    }
}
