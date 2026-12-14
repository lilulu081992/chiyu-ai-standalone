package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 感控与设备的写入命令。 */
public final class InfectionCommands {

    private InfectionCommands() {
    }

    public record EquipmentCommand(String name, String category, String brand, String model,
                                   String serialNo, String location, String owner,
                                   LocalDate purchaseDate, LocalDate warrantyUntil,
                                   String remark) {
    }

    public record EquipmentStatusCommand(String status) {
    }

    public record MaintenanceCommand(Long equipmentId, String maintType, LocalDate doneDate,
                                     LocalDate nextDueDate, BigDecimal cost, String vendor,
                                     String content, String result, String operator) {
    }

    public record DisinfectionCommand(String batchNo, String method, String equipmentName,
                                      LocalDateTime startedAt, LocalDateTime endedAt,
                                      BigDecimal temperature, Integer durationMin, Integer packCount,
                                      String monitorResult, String operator, String reviewer,
                                      String remark) {
    }

    /** 监测判读单独一个动作：灭菌完先 PENDING，判读后才 PASS/FAIL */
    public record MonitorCommand(String monitorResult, String reviewer, String remark) {
    }

    public record WasteCommand(LocalDate recordDate, String category, BigDecimal weightKg,
                               Integer bagCount, Integer boxCount, String handoverPerson,
                               String receiverOrg, String manifestNo, String disposalMethod,
                               String remark) {
    }
}
