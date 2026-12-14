package com.chiyu;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 齿语 AI - 口腔机构智能电话客服后端入口。
 */
@SpringBootApplication
@EnableScheduling
@MapperScan("com.chiyu.repository")
public class ChiyuApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChiyuApplication.class, args);
    }
}
