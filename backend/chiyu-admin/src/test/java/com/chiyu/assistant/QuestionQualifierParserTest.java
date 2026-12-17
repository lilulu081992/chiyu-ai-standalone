package com.chiyu.assistant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QuestionQualifierParserTest {

    private final QuestionQualifierParser parser = new QuestionQualifierParser();

    @Test
    @DisplayName("抽取时间、医生、门店限定；泛称不算限定")
    void extractsQualifiers() {
        var q = parser.parse("望京店李主任上个月做了多少业绩");
        assertThat(q.period()).isEqualTo("上个月");
        assertThat(q.doctorKeyword()).isEqualTo("李主任");
        assertThat(q.storeKeyword()).isEqualTo("望京店");

        var generic = parser.parse("今年各位医生的业绩排行");
        assertThat(generic.period()).isEqualTo("今年");
        assertThat(generic.doctorKeyword()).isNull();
        assertThat(generic.storeKeyword()).isNull();
    }

    @Test
    @DisplayName("「到店 / 门诊量 / 每家门店」这类动作或频率词不能被当成店名")
    void doesNotTreatActionsAsStores() {
        assertThat(parser.parse("今年每月到店人次趋势").storeKeyword()).isNull();
        assertThat(parser.parse("本月门诊量怎么样").storeKeyword()).isNull();
        assertThat(parser.parse("每家门店的收入对比").storeKeyword()).isNull();
        assertThat(parser.parse("今天进店了多少人").storeKeyword()).isNull();
        assertThat(parser.parse("望京店本月到店人次").storeKeyword()).isEqualTo("望京店");
        assertThat(parser.parse("国贸门诊上个月收入").storeKeyword()).isEqualTo("国贸门诊");
    }
}
