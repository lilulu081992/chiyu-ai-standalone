package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 本地知识库条目。
 * <p>
 * 定位：结构化数据答不了的问题走这里。比如"拔牙后多久能吃东西""可以用医保吗"
 * "小孩几岁开始矫正"——这类问题没有对应的价格或排班，但与患者决策强相关。
 * <p>
 * {@code keywords} 是逗号分隔的口语说法，检索时按命中数打分：患者不会照着你写的
 * 问法去问，必须让"能刷医保吗""医保卡能用吗"都能命中同一条。
 * <p>
 * {@code status} 为 0 的条目不参与检索——停用是运营下架错误话术的唯一手段，
 * 所以检索必须严格过滤，不能"降权返回"。
 */
@Data
@TableName("kb_article")
public class KbArticle {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 分类：价格/就诊须知/医保/术后护理/儿童/其他，仅用于运营归类 */
    private String category;

    private String question;

    private String answer;

    /** 口语别名，逗号分隔 */
    private String keywords;

    /** 优先级，越大越优先；同分时按命中数决定 */
    private Integer priority;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private Integer hitCount;

    private LocalDateTime lastHitAt;

    /** CONSOLE 手工录入 / IMPORT 批量导入 */
    private String source;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
