package com.chiyu.common;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * 严格日期反序列化（R6-P1-8）：只接受 yyyy-MM-dd，
 * 带时间的字符串（如 2026-12-20T10:00:00）直接报错，不再被静默截断成日期。
 */
public class StrictLocalDateDeserializer extends JsonDeserializer<LocalDate> {

    @Override
    public LocalDate deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        String raw = p.getValueAsString();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim();
        if (text.length() != 10 || text.charAt(4) != '-' || text.charAt(7) != '-') {
            throw JsonMappingException.from(p, "日期格式应为 yyyy-MM-dd（不能带时间部分）：" + raw);
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw JsonMappingException.from(p, "日期格式应为 yyyy-MM-dd：" + raw);
        }
    }
}
