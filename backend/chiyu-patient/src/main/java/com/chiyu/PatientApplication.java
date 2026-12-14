package com.chiyu;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 齿语 AI - 患者端应用入口（微信小程序后端）。
 * <p>
 * 与管理端分开部署：只装配患者登录、门店目录、自助预约、在线咨询与营销活动，
 * 不加载员工鉴权、AI 电话、语音网关与计费相关组件。
 */
@SpringBootApplication
@MapperScan("com.chiyu.repository")
public class PatientApplication {

    public static void main(String[] args) {
        SpringApplication.run(PatientApplication.class, args);
    }
}
