package com.chiyu.api;

import com.chiyu.common.R;
import com.chiyu.patient.PatientAuthSupport;
import com.chiyu.share.ShareService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 患者分享：我的短链 / 小程序码，以及短码公开解析。 */
@Tag(name = "患者端-分享", description = "门店分享短链、小程序码与邀请奖励入口")
@RestController
@RequestMapping("/api/v1/public/patient/share")
public class ShareController {

    private final ShareService shareService;
    private final PatientAuthSupport authSupport;

    public ShareController(ShareService shareService, PatientAuthSupport authSupport) {
        this.shareService = shareService;
        this.authSupport = authSupport;
    }

    @Operation(summary = "我的分享短链与小程序码", description = "同一患者在同一门店复用同一条短链；返回可复制的短链和带推荐参数的码图")
    @GetMapping("/my")
    public R<ShareService.LinkView> my(
            @RequestParam Long storeId,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            HttpServletRequest request) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(shareService.myLink(patientId, storeId, shareService.baseUrl(request)));
    }

    @Operation(summary = "解析分享短码", description = "公开接口，供短链落地页展示门店与小程序码")
    @GetMapping("/{code}")
    public R<ShareService.LinkView> resolve(@PathVariable String code, HttpServletRequest request) {
        return R.ok(shareService.resolve(code, shareService.baseUrl(request)));
    }
}
