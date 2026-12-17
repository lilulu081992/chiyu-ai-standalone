package com.chiyu.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** UTF-8→cp1252 二次编码可逆修复：导入链路乱码防止回归。 */
class TextRepairTest {

    @Test
    @DisplayName("cp1252 乱码可还原为中文，含 C1 控制区的 latin1 回退也生效")
    void repairsCp1252Mojibake() {
        assertThat(TextRepair.repair("å•†æˆ·ç®¡ç\u0090†")).isEqualTo("商户管理");
        assertThat(TextRepair.repair("åˆ©å¤šå\u008d¡å› æ³¨å°„æ¶²")).isEqualTo("利多卡因注射液");
        assertThat(TextRepair.repair("é¢Œé—´ç»“æ‰Žè´¹")).isEqualTo("颌间结扎费");
    }

    @Test
    @DisplayName("正常中文、英文与空值不被误改")
    void keepsHealthyText() {
        assertThat(TextRepair.repair("商户管理")).isEqualTo("商户管理");
        assertThat(TextRepair.repair("3M Z350 XT")).isEqualTo("3M Z350 XT");
        assertThat(TextRepair.repair(null)).isNull();
        assertThat(TextRepair.repair("  ")).isEqualTo("  ");
    }

    @Test
    @DisplayName("公共文本入口统一修复，价目/库存/患者导入都走这里")
    void textsTrimRepairs() {
        assertThat(Texts.trimToNull("  å®¢å\u008d•ä»·  ")).isEqualTo("客单价");
        assertThat(Texts.requireText("å•†æˆ·ç®¡ç\u0090†", "名称", 32)).isEqualTo("商户管理");
    }
}
