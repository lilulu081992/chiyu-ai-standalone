package com.chiyu.dto;

import java.time.LocalDate;

/**
 * 患者端请求体。
 */
public final class PatientRequests {

    private PatientRequests() {
    }

    /**
     * wx.login 的 code，可选带上昵称与头像。
     * ref 为分享短码：好友扫推荐人的码或从短链进入时带上，用于给推荐人发放分享积分。
     */
    public record Login(String code, String nickname, String avatarUrl, String ref) {
        /** 兼容不带分享参数的旧调用 */
        public Login(String code, String nickname, String avatarUrl) {
            this(code, nickname, avatarUrl, null);
        }
    }

    /**
     * 绑定手机号。二选一：
     * <ul>
     *   <li>code：微信 getPhoneNumber 回调凭证，生产使用；</li>
     *   <li>phone：本地演示或用户手动输入，服务端校验格式后立即脱敏。</li>
     * </ul>
     */
    public record BindPhone(String code, String phone) {
    }

    public record Book(Long storeId, Long doctorId, Long serviceItemId,
                       LocalDate date, String time, String patientName) {
    }

    public record ChatOpen(Long storeId) {
    }

    public record ChatTurn(Long storeId, String text) {
    }

    /**
     * 营销活动领奖资料。
     * source 取值 SHARE / STORE / DIRECT，仅用于归因；referrer 为分享人标识。
     */
    public record Claim(String name, String phone, String source, String referrer) {
    }
}
