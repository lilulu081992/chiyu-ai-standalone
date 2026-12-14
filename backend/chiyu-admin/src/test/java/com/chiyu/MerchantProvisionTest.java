package com.chiyu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthService;
import com.chiyu.common.BizException;
import com.chiyu.domain.SysUserTenant;
import com.chiyu.dto.CreateMerchantCommand;
import com.chiyu.dto.LoginRequest;
import com.chiyu.dto.MerchantDetail;
import com.chiyu.dto.MerchantProvisionResult;
import com.chiyu.dto.MerchantUpdateCommand;
import com.chiyu.dto.MerchantView;
import com.chiyu.dto.StoreCommand;
import com.chiyu.dto.StoreView;
import com.chiyu.merchant.MerchantService;
import com.chiyu.repository.SysUserTenantMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 商户开通链路的集成验证：一次提交要同时产出商户、门店、管理员账号，
 * 并且这个账号必须能真的登录进来。这是"给客户开号"这个动作的核心不变量。
 */
@SpringBootTest
@ActiveProfiles("local")
class MerchantProvisionTest {

    @Autowired
    private MerchantService merchantService;

    @Autowired
    private AuthService authService;

    @Autowired
    private SysUserTenantMapper userTenantMapper;

    @Test
    @DisplayName("开通商户：一次产出商户 + 首店 + 管理员账号，且账号可登录")
    void provisionCreatesEverything() {
        String username = "1880000" + (System.currentTimeMillis() % 10000);

        MerchantProvisionResult result = merchantService.create(new CreateMerchantCommand(
                "测试连锁口腔", null, "刘总", "18800001111",
                null, null, 12, 2, "集成测试数据",
                new StoreCommand("测试门店（朝阳店）", "010-66660001", "400-666-0001",
                        "刘店长", "18800001111", "09:00–18:00", "朝阳路 1 号", "地库免费", null),
                username, "刘总", username));

        assertThat(result.merchant().code()).startsWith("MY-");
        assertThat(result.merchant().storeCount()).isEqualTo(1);
        assertThat(result.merchant().statusText()).isEqualTo("服务中");
        assertThat(result.merchant().daysLeft()).isGreaterThan(300);

        assertThat(result.credential().initialPassword()).hasSize(12);
        assertThat(result.credential().initialPassword()).isNotBlank();

        // 初始密码必须真的能登录，否则"开号"这个动作是假的
        var login = authService.login(new LoginRequest(result.credential().username(),
                result.credential().initialPassword()));
        assertThat(login.token()).isNotBlank();
        assertThat(login.mustChangePassword()).isTrue();
        assertThat(login.tenants()).hasSize(1);
        assertThat(login.tenants().get(0).roleCode()).isEqualTo("TENANT_ADMIN");
    }

    @Test
    @DisplayName("加开门店受合同上限约束，且会把现有管理员自动授权到新店")
    void addStoreHonoursQuotaAndGrantsAdmin() {
        String username = "1880001" + (System.currentTimeMillis() % 10000);
        MerchantProvisionResult created = merchantService.create(new CreateMerchantCommand(
                "测试连锁（上限 2 店）", null, "陈总", "18800002222",
                null, null, 24, 2, null,
                new StoreCommand("一店", "010-66660011", "400-666-0011",
                        null, null, null, null, null, new BigDecimal("3000")),
                username, "陈总", username));

        Long merchantId = created.merchant().id();
        StoreView second = merchantService.addStore(merchantId, new StoreCommand(
                "二店", "010-66660012", "400-666-0012", null, null, null, null, null, null));
        assertThat(second.name()).isEqualTo("二店");
        assertThat(second.transferEnabled()).isZero();

        // 管理员应已自动获得新门店授权
        long adminId = userTenantMapper.selectList(new LambdaQueryWrapper<SysUserTenant>()
                        .eq(SysUserTenant::getTenantId, second.id()))
                .stream().map(SysUserTenant::getUserId).findFirst().orElse(0L);
        assertThat(adminId).isPositive();
        Long links = userTenantMapper.selectCount(new LambdaQueryWrapper<SysUserTenant>()
                .eq(SysUserTenant::getUserId, adminId));
        assertThat(links).isEqualTo(2L);

        // 第 3 家超出上限，必须报错而不是静默开通
        assertThatThrownBy(() -> merchantService.addStore(merchantId, new StoreCommand(
                "三店", "010-66660013", "400-666-0013", null, null, null, null, null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("合同上限");
    }

    @Test
    @DisplayName("编辑商户资料：名称与联系人可改，合同编号保持不变")
    void updateMerchantProfile() {
        String username = "1880004" + (System.currentTimeMillis() % 10000);
        MerchantProvisionResult created = merchantService.create(new CreateMerchantCommand(
                "编辑前商户名", null, "周总", "18800005555", null, null, 12, 1, null,
                new StoreCommand("编辑店", "010-66660041", "400-666-0041",
                        null, null, null, null, null, null),
                username, "周总", username));

        String code = created.merchant().code();
        MerchantView updated = merchantService.updateProfile(created.merchant().id(),
                new MerchantUpdateCommand("编辑后商户名", "新联系人", "010-88886666"));

        assertThat(updated.name()).isEqualTo("编辑后商户名");
        assertThat(updated.contactName()).isEqualTo("新联系人");
        assertThat(updated.contactPhone()).isEqualTo("010-88886666");
        assertThat(updated.code()).isEqualTo(code);
    }

    @Test
    @DisplayName("详情接口能看到门店与账号，且不返回密码摘要")
    void detailHidesSecret() {
        String username = "1880002" + (System.currentTimeMillis() % 10000);
        MerchantProvisionResult created = merchantService.create(new CreateMerchantCommand(
                "测试详情商户", null, "赵总", "18800003333", null, null, 6, 1, null,
                new StoreCommand("详情店", "010-66660021", "400-666-0021",
                        null, null, null, null, null, null),
                username, "赵总", username));

        MerchantDetail detail = merchantService.detail(created.merchant().id());
        assertThat(detail.stores()).hasSize(1);
        assertThat(detail.accounts()).isNotEmpty();
        assertThat(detail.accounts().get(0).username()).isEqualTo(username);
        assertThat(detail.accounts().get(0).roleCode()).isEqualTo("TENANT_ADMIN");
        // AccountView 结构里根本没有密码字段，这里断言一遍防止以后有人加回去
        assertThat(List.of(detail.accounts().get(0).getClass().getRecordComponents())
                .stream().map(c -> c.getName()).toList())
                .doesNotContain("password", "passwordHash");
    }

    @Test
    @DisplayName("续费从原到期日顺延；已过期则从今天起算")
    void renewExtendsFromCorrectBase() {
        String username = "1880003" + (System.currentTimeMillis() % 10000);
        LocalDate start = LocalDate.now().minusMonths(13);
        LocalDate end = LocalDate.now().minusMonths(1);
        MerchantProvisionResult created = merchantService.create(new CreateMerchantCommand(
                "测试续费商户", null, "孙总", "18800004444",
                start, end, null, 1, null,
                new StoreCommand("续费店", "010-66660031", "400-666-0031",
                        null, null, null, null, null, null),
                username, "孙总", username));

        assertThat(created.merchant().daysLeft()).isNegative();
        assertThat(created.merchant().statusText()).startsWith("已到期");

        var renewed = merchantService.renewService(created.merchant().id(), 12);
        // 已过期的不能用旧到期日累加，否则续了等于没续
        assertThat(renewed.serviceEnd()).isAfter(LocalDate.now().plusMonths(11));
        assertThat(renewed.statusText()).isEqualTo("服务中");
    }
}
