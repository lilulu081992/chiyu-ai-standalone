package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 患者端视图对象。
 * <p>
 * 全部显式建模，避免把 domain 对象直接吐给小程序：
 * domain 里含 tenantId、status、hisDoctorId 等内部字段，暴露出去既无必要也是信息泄露。
 */
public final class PatientViews {

    private PatientViews() {
    }

    /** 门店卡片 */
    public record Store(Long id, String name, String address, String businessHours,
                        String parking, String publicPhone, boolean miniappEnabled) {
    }

    /** 门店小程序能力开关：未开通时前端展示"未开通"与门店电话 */
    public record StoreFeatures(Long storeId, String storeName, String publicPhone,
                                boolean miniappEnabled, boolean marketingEnabled,
                                boolean aiPhoneEnabled) {
    }

    public record Service(Long id, String name, String category,
                          BigDecimal priceMin, BigDecimal priceMax, String priceUnit) {
    }

    public record Doctor(Long id, String name, String title, String specialty,
                         String scheduleDays, String scheduleSlots) {
    }

    public record StoreOverview(Store store, List<Service> services, List<Doctor> doctors) {
    }

    /** totalPoints：所有门店积分合计，用于「我的」页账号旁直接展示 */
    public record Profile(Long id, String nickname, String avatarUrl,
                          String phoneMasked, boolean phoneBound, int totalPoints) {
        public Profile(Long id, String nickname, String avatarUrl,
                       String phoneMasked, boolean phoneBound) {
            this(id, nickname, avatarUrl, phoneMasked, phoneBound, 0);
        }
    }

    public record LoginResult(String token, long expiresIn, Profile patient) {
    }

    public record Appointment(Long id, Long storeId, String storeName, String doctorName,
                              String serviceName, LocalDate date, String time,
                              String status, LocalDateTime createdAt) {
    }

    /** 营销活动详情。claimed 为当前患者的领取状态，claim 为已领取时的权益详情 */
    public record Campaign(Long id, Long storeId, String storeName, String storeAddress,
                           String storePhone, String title, String subtitle, String description,
                           String rewardType, String rewardName, Integer rewardValue,
                           String rewardUnit, String rewardThreshold,
                           LocalDateTime startAt, LocalDateTime endAt,
                           Integer totalStock, Integer claimedCount,
                           boolean claimed, CampaignClaim claim) {
    }

    /** 领取记录 */
    public record CampaignClaim(Long id, Long campaignId, String campaignTitle, String storeName,
                                String rewardType, String rewardName, Integer rewardValue,
                                String rewardUnit, String rewardCode, String status,
                                String source, LocalDateTime createdAt) {
    }
}
