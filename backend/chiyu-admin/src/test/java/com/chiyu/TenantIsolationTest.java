package com.chiyu;

import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ServiceItem;
import com.chiyu.repository.ServiceItemMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 门店隔离验证。
 * <p>
 * 一旦 A 门店问到 B 门店的价格，客户基本就丢了，所以这是必须守住的一条线。
 * v2 里 tenant 语义是"一家门店"，多门店连锁就是多个 tenant。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class TenantIsolationTest {

    @Autowired
    private ServiceItemMapper serviceItemMapper;

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("两个门店的项目价格互不可见")
    void servicesAreIsolatedByTenant() {
        TenantContext.set(1001L);
        List<ServiceItem> storeA = serviceItemMapper.selectList(null);
        assertThat(storeA).isNotEmpty();
        assertThat(storeA).allMatch(i -> i.getTenantId().equals(1001L));

        // 门店 1002 写入一条专属项目
        TenantContext.set(1002L);
        ServiceItem item = new ServiceItem();
        item.setTenantId(1002L);
        item.setCode("B-ONLY-1");
        item.setName("门店B专属项目");
        item.setCategory("种植");
        item.setAlias("专属");
        item.setPriceMin(new BigDecimal("9999.00"));
        item.setPriceUnit("颗");
        item.setStatus(1);
        serviceItemMapper.insert(item);

        List<ServiceItem> storeB = serviceItemMapper.selectList(null);
        assertThat(storeB).isNotEmpty();
        assertThat(storeB).allMatch(i -> i.getTenantId().equals(1002L));
        assertThat(storeB).anyMatch(i -> "门店B专属项目".equals(i.getName()));

        // 切回门店 1001，不应看到 1002 的数据
        TenantContext.set(1001L);
        List<ServiceItem> backToA = serviceItemMapper.selectList(null);
        assertThat(backToA).noneMatch(i -> "门店B专属项目".equals(i.getName()));
    }

    @Test
    @DisplayName("同一连锁下两家门店的价格可以不同")
    void sameChainDifferentPrice() {
        TenantContext.set(1001L);
        Integer priceA = serviceItemMapper.selectList(null).stream()
                .filter(i -> "CLE-US".equals(i.getCode()))
                .map(i -> i.getPriceMin().intValue())
                .findFirst().orElse(-1);

        TenantContext.set(1002L);
        Integer priceB = serviceItemMapper.selectList(null).stream()
                .filter(i -> "CLE-US".equals(i.getCode()))
                .map(i -> i.getPriceMin().intValue())
                .findFirst().orElse(-1);

        assertThat(priceA).isEqualTo(298);
        assertThat(priceB).isEqualTo(318);
    }
}
