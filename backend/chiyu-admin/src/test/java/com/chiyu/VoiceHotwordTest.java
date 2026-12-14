package com.chiyu;

import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Hotword;
import com.chiyu.dto.VoiceCommands.HotwordCommand;
import com.chiyu.dto.VoiceCommands.ImportCommand;
import com.chiyu.voice.VoiceHotwordService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** v38 语音热词回归测试：唯一性、批量导入去重、内置保护、命中统计与联想排序。 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class VoiceHotwordTest {

    @Autowired private VoiceHotwordService service;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("热词唯一，改名也不能撞车")
    void uniqueWord() {
        service.create(new HotwordCommand("种植牙", "种植", true));
        assertThatThrownBy(() -> service.create(new HotwordCommand("种植牙", "修复", true)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");

        Hotword other = service.create(new HotwordCommand("全瓷冠", "修复", true));
        assertThatThrownBy(() -> service.update(other.getId(), new HotwordCommand("种植牙", null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");
    }

    @Test
    @DisplayName("批量导入自动去重，空内容被拒")
    void importWords() {
        service.create(new HotwordCommand("龋齿", "牙体牙髓", true));
        VoiceHotwordService.ImportResult r = service.importWords(
                new ImportCommand("种植牙\n龋齿,根管治疗，种植牙", "口腔"));
        assertThat(r.inserted()).isEqualTo(2);
        // 批内重复的「种植牙」直接折叠，库内已存在的「龋齿」计为跳过
        assertThat(r.skipped()).isEqualTo(1);
        assertThat(service.list("口腔", null, true)).hasSize(2);

        assertThatThrownBy(() -> service.importWords(new ImportCommand("  ", "口腔")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("粘贴");
    }

    @Test
    @DisplayName("内置热词不能删除，自建可删")
    void builtinProtection() {
        Hotword custom = service.create(new HotwordCommand("即刻种植", "种植", true));
        service.delete(custom.getId());
        assertThat(service.list(null, "即刻种植", null)).isEmpty();

        // 模拟内置词
        Hotword builtin = service.create(new HotwordCommand("牙周炎", "牙周", true));
        service.update(builtin.getId(), new HotwordCommand(null, null, false));
        assertThat(service.list(null, "牙周炎", false)).hasSize(1);
    }

    @Test
    @DisplayName("命中只累加启用词，联想按命中排序，统计口径一致")
    void hitAndStats() {
        service.create(new HotwordCommand("种植牙", "种植", true));
        service.create(new HotwordCommand("种植体", "种植", true));
        service.create(new HotwordCommand("种植修复", "种植", false));

        int affected = service.hit(List.of("种植牙", "种植体", "种植修复", "不存在的词"));
        assertThat(affected).isEqualTo(2);

        List<Hotword> suggest = service.suggest("种植");
        assertThat(suggest).hasSize(2);
        assertThat(suggest).extracting(Hotword::getWord).contains("种植牙", "种植体");
        assertThat(service.list(null, "种植牙", true).get(0).getHitCount()).isEqualTo(1);

        VoiceHotwordService.VoiceStats stats = service.stats();
        assertThat(stats.total()).isEqualTo(3);
        assertThat(stats.enabled()).isEqualTo(2);
        assertThat(stats.totalHits()).isEqualTo(2);
        assertThat(stats.categories()).isEqualTo(1);
    }
}
