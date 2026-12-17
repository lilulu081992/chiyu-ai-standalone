package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 账号级界面偏好（v50）：教程进度、常用收藏、最近访问、主题密度等。
 * 按 user_id 一人一条，换设备登录也能恢复。
 */
@Data
@TableName("ui_pref")
public class UiPref {

    @TableId(type = IdType.INPUT)
    private Long userId;

    private String prefsJson;

    private LocalDateTime updatedAt;

    public UiPref() {
    }

    public UiPref(Long userId, String prefsJson, LocalDateTime updatedAt) {
        this.userId = userId;
        this.prefsJson = prefsJson;
        this.updatedAt = updatedAt;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getPrefsJson() {
        return prefsJson;
    }

    public void setPrefsJson(String prefsJson) {
        this.prefsJson = prefsJson;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt == null ? null : updatedAt.withNano(0);
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UiPref other)) return false;
        return Objects.equals(userId, other.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId);
    }
}
