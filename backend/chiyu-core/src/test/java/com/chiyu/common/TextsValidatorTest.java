package com.chiyu.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P1-6/7：文本校验器新增的日期与身份证校验。
 * 覆盖清单里「未来生日」「非法身份证」「过去日期」三类负向用例。
 */
class TextsValidatorTest {

    @Test
    @DisplayName("P1-6：生日不得晚于今天，今天是边界可通过")
    void birthdayRejectsFuture() {
        assertThatThrownBy(() -> Texts.birthday(LocalDate.now().plusDays(1)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不能晚于今天");
        assertThat(Texts.birthday(LocalDate.now())).isEqualTo(LocalDate.now());
    }

    @Test
    @DisplayName("P1-6：过去生日与空生日合法")
    void birthdayAllowsPastAndNull() {
        LocalDate past = LocalDate.of(1990, 1, 1);
        assertThat(Texts.birthday(past)).isEqualTo(past);
        assertThat(Texts.birthday(null)).isNull();
    }

    @Test
    @DisplayName("P1-7：过去日期被拒绝，今天与未来合法")
    void notPastGuard() {
        assertThatThrownBy(() -> Texts.notPast(LocalDate.now().minusDays(1), "日期"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不能早于今天");
        assertThat(Texts.notPast(LocalDate.now(), "日期")).isEqualTo(LocalDate.now());
        assertThat(Texts.notPast(LocalDate.now().plusDays(3), "日期"))
                .isEqualTo(LocalDate.now().plusDays(3));
    }

    @Test
    @DisplayName("P1-6：非法身份证被拒绝（位数、校验位）")
    void idCardRejectsInvalid() {
        assertThatThrownBy(() -> Texts.idCard("123")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> Texts.idCard("123456789012345678"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("校验位");
    }

    @Test
    @DisplayName("P1-6：合法 18 位身份证（含 X 结尾）与空值通过")
    void idCardAcceptsValid() {
        // 校验位经算法验证的样例
        String valid = "11010519491231002X";
        assertThat(Texts.idCard(valid)).isEqualTo(valid);
        assertThat(Texts.idCard(null)).isNull();
        assertThat(Texts.idCard("")).isNull();
    }
}
