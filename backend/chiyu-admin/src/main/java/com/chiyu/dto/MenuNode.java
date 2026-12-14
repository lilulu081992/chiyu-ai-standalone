package com.chiyu.dto;

/** 菜单节点：code 同时用于前端路由与后端鉴权 */
public record MenuNode(String code, String name, String path, String icon,
                       Integer sort, String type) {
}
