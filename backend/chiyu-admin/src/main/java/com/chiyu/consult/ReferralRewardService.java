package com.chiyu.consult;

import com.chiyu.points.PointsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 转介奖励发放：必须走独立事务。
 * <p>
 * 积分发放会因营销未开通、介绍人未关联小程序等原因失败；若和转介状态更新共用一个事务，
 * 失败会把外层事务标记为 rollback-only，导致「转介已成交但接口报 500」。
 * 这里用 REQUIRES_NEW 隔离，失败只回滚发放动作，外层照常记录「待发放」。
 * 异常必须抛出方法外，由调用方捕获，不能在此处吞掉。
 */
@Service
public class ReferralRewardService {

    private final PointsService pointsService;

    public ReferralRewardService(PointsService pointsService) {
        this.pointsService = pointsService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void grant(Long patientId, int points, String remark) {
        pointsService.adjust(patientId, points, remark);
    }
}
