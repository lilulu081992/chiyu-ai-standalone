package com.chiyu.backup;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.BackupConfig;
import com.chiyu.domain.BackupRecord;
import com.chiyu.dto.BackupCommands.ConfigCommand;
import com.chiyu.repository.BackupConfigMapper;
import com.chiyu.repository.BackupRecordMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import javax.sql.DataSource;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 备份中心（迁移自「智齿云」backup_config / backup_records 与手动、还原前自动备份链路）。
 * <p>
 * 设计取舍：
 * <ul>
 *   <li>只备份带 tenant_id 的业务表，且排除 sys_* 与备份自身的元数据表 ——
 *       还原一份旧快照不应该把账号权限一起倒回去，也不该产生递归备份；</li>
 *   <li>快照落 JSON 文件（人可读、可拷走），元信息入库，下载带鉴权；</li>
 *   <li>还原前默认先自动备份（PRE_RESTORE），还原失败仍能退回；</li>
 *   <li>还原按「列交集 + 类型转换」写入，旧快照缺新列时不会直接报错；</li>
 *   <li>超过保留天数的备份连同文件一起清理。</li>
 * </ul>
 */
@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);

    public static final String FORMAT = "chiyu-backup-v1";

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /** 元数据表不参与备份，避免备份文件里再套备份记录。 */
    private static final Set<String> EXCLUDED_TABLES = Set.of("backup_record", "backup_config");

    private static final long MAX_RESTORE_BYTES = 200L * 1024 * 1024;

    private static final int MAX_LIST = 200;

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;
    private final BackupConfigMapper configMapper;
    private final BackupRecordMapper recordMapper;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    /** 默认备份目录，可由 chiyu.backup.dir 或门店配置覆盖 */
    private final String defaultDir;

    public BackupService(JdbcTemplate jdbc, DataSource dataSource,
                         BackupConfigMapper configMapper, BackupRecordMapper recordMapper,
                         ObjectMapper json, PlatformTransactionManager txManager,
                         @Value("${chiyu.backup.dir:}") String defaultDir) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
        this.configMapper = configMapper;
        this.recordMapper = recordMapper;
        this.json = json;
        this.tx = new TransactionTemplate(txManager);
        this.defaultDir = defaultDir;
    }

    // ------------------------------------------------------------------ 配置

    /** 当前门店备份配置；首次访问落默认值（保留 30 天、还原前自动备份）。 */
    public BackupConfig config() {
        Long tenantId = TenantContext.require();
        BackupConfig cfg = configMapper.selectOne(new LambdaQueryWrapper<BackupConfig>()
                .eq(BackupConfig::getTenantId, tenantId));
        if (cfg == null) {
            cfg = new BackupConfig();
            cfg.setTenantId(tenantId);
            cfg.setAutoBeforeRestore(1);
            cfg.setAutoBackup(1);
            cfg.setKeepDays(30);
            cfg.setCreatedAt(LocalDateTime.now());
            cfg.setUpdatedAt(LocalDateTime.now());
            configMapper.insert(cfg);
        }
        return cfg;
    }

    public BackupConfig updateConfig(ConfigCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少备份配置");
        }
        BackupConfig cfg = config();
        if (cmd.keepDays() != null) {
            if (cmd.keepDays() < 0 || cmd.keepDays() > 3650) {
                throw new BizException(400, "保留天数需在 0~3650 之间，0 表示永久保留");
            }
            cfg.setKeepDays(cmd.keepDays());
        }
        if (cmd.autoBeforeRestore() != null) {
            cfg.setAutoBeforeRestore(cmd.autoBeforeRestore() ? 1 : 0);
        }
        if (cmd.autoBackup() != null) {
            cfg.setAutoBackup(cmd.autoBackup() ? 1 : 0);
        }
        if (cmd.dir() != null) {
            String dir = cmd.dir().trim();
            if (dir.length() > 255) {
                throw new BizException(400, "备份目录路径太长");
            }
            if (!dir.isEmpty()) {
                Path p = Paths.get(dir);
                if (!p.isAbsolute()) {
                    throw new BizException(400, "备份目录请填绝对路径，例如 D:\\chiyu-backups");
                }
                try {
                    Files.createDirectories(p);
                } catch (IOException e) {
                    throw new BizException(400, "备份目录无法创建：" + e.getMessage());
                }
                if (!Files.isWritable(p)) {
                    throw new BizException(400, "备份目录不可写：" + dir);
                }
            }
            cfg.setDir(dir.isEmpty() ? null : dir);
        }
        cfg.setUpdatedAt(LocalDateTime.now());
        configMapper.updateById(cfg);
        return cfg;
    }

    // ------------------------------------------------------------------ 查询

    /** 备份总览：最近一次成功备份、数量、占用空间。 */
    public record BackupStats(String lastBackupAt, String lastBackupBy, String lastBackupNo,
                              long recordCount, long successCount, long failedCount,
                              long totalSizeBytes, int keepDays, boolean autoBeforeRestore,
                              String dir, boolean customDir, boolean autoBackup) {
    }

    public BackupStats stats() {
        Long tenantId = TenantContext.require();
        BackupConfig cfg = config();
        List<BackupRecord> all = recordMapper.selectList(new LambdaQueryWrapper<BackupRecord>()
                .eq(BackupRecord::getTenantId, tenantId)
                .orderByDesc(BackupRecord::getCreatedAt));
        long ok = all.stream().filter(r -> "SUCCESS".equals(r.getStatus())).count();
        long fail = all.size() - ok;
        long size = all.stream().filter(r -> "SUCCESS".equals(r.getStatus()))
                .mapToLong(r -> r.getSizeBytes() == null ? 0 : r.getSizeBytes()).sum();
        BackupRecord last = all.stream().filter(r -> "SUCCESS".equals(r.getStatus()))
                .findFirst().orElse(null);
        String dir = resolveDir(cfg).toString();
        return new BackupStats(
                last == null || last.getCreatedAt() == null ? null : last.getCreatedAt().toString(),
                cfg.getLastBackupBy(), last == null ? null : last.getBackupNo(),
                all.size(), ok, fail, size,
                cfg.getKeepDays() == null ? 30 : cfg.getKeepDays(),
                cfg.getAutoBeforeRestore() != null && cfg.getAutoBeforeRestore() == 1,
                dir, cfg.getDir() != null && !cfg.getDir().isBlank(),
                cfg.getAutoBackup() == null || cfg.getAutoBackup() == 1);
    }

    /**
     * 每日定时备份：遍历开启自动备份的门店，当天已有成功备份则跳过（重启/多实例不会重复刷文件）。
     *
     * @return 本次实际备份的门店数
     */
    public int runAutoBackups() {
        List<BackupConfig> configs = configMapper.selectList(new LambdaQueryWrapper<BackupConfig>()
                .and(w -> w.isNull(BackupConfig::getAutoBackup).or().eq(BackupConfig::getAutoBackup, 1)));
        int done = 0;
        Long previous = TenantContext.get();
        for (BackupConfig cfg : configs) {
            try {
                TenantContext.set(cfg.getTenantId());
                Long today = recordMapper.selectCount(new LambdaQueryWrapper<BackupRecord>()
                        .eq(BackupRecord::getTenantId, cfg.getTenantId())
                        .eq(BackupRecord::getMode, "AUTO")
                        .eq(BackupRecord::getStatus, "SUCCESS")
                        .ge(BackupRecord::getCreatedAt, LocalDate.now().atStartOfDay()));
                if (today != null && today > 0) {
                    continue;
                }
                backup("AUTO", "每日自动备份", "系统定时任务");
                done++;
            } catch (RuntimeException e) {
                log.warn("门店 {} 自动备份失败：{}", cfg.getTenantId(), e.getMessage());
            } finally {
                if (previous == null) {
                    TenantContext.clear();
                } else {
                    TenantContext.set(previous);
                }
            }
        }
        return done;
    }

    public List<BackupRecord> records() {
        Long tenantId = TenantContext.require();
        return recordMapper.selectList(new LambdaQueryWrapper<BackupRecord>()
                .eq(BackupRecord::getTenantId, tenantId)
                .orderByDesc(BackupRecord::getCreatedAt)
                .last("LIMIT " + MAX_LIST));
    }

    // ------------------------------------------------------------------ 备份

    /** 手动备份。 */
    public BackupRecord backup(String operator) {
        return backup("MANUAL", "手动备份", operator);
    }

    /** 执行一次快照。mode 取 MANUAL / AUTO / PRE_RESTORE。 */
    public BackupRecord backup(String mode, String remark, String operator) {
        Long tenantId = TenantContext.require();
        BackupConfig cfg = config();
        Path dir = resolveDir(cfg);
        String stamp = LocalDateTime.now().format(STAMP);
        String filename = "backup_" + mode.toLowerCase(Locale.ROOT) + "_" + stamp
                + "_" + UUID.randomUUID().toString().substring(0, 6) + ".json";
        BackupRecord record = new BackupRecord();
        record.setTenantId(tenantId);
        record.setBackupNo("BK" + stamp + UUID.randomUUID().toString().substring(0, 3).toUpperCase(Locale.ROOT));
        record.setMode(mode);
        record.setFileName(filename);
        record.setDir(dir.toString());
        record.setStatus("FAILED");
        record.setRemark(remark);
        record.setCreatedBy(operator);
        record.setCreatedAt(LocalDateTime.now());
        record.setSizeBytes(0L);
        record.setTableCount(0);
        record.setRowCount(0L);

        try {
            Snapshot snapshot = dump(tenantId);
            byte[] bytes = json.writerWithDefaultPrettyPrinter().writeValueAsBytes(snapshot.payload());
            Path target = dir.resolve(filename);
            Files.write(target, bytes);
            record.setSizeBytes((long) bytes.length);
            record.setTableCount(snapshot.tableCount());
            record.setRowCount(snapshot.rowCount());
            record.setStatus("SUCCESS");
            record.setRemark(remark + "，共 " + snapshot.tableCount() + " 张表 "
                    + snapshot.rowCount() + " 行");
            recordMapper.insert(record);

            cfg.setLastBackupAt(record.getCreatedAt());
            cfg.setLastBackupBy(operator);
            cfg.setUpdatedAt(LocalDateTime.now());
            configMapper.updateById(cfg);

            cleanup(tenantId, cfg.getKeepDays() == null ? 30 : cfg.getKeepDays(), record.getId());
            return record;
        } catch (IOException | SQLException | RuntimeException e) {
            log.warn("备份失败 tenant={} mode={}", tenantId, mode, e);
            record.setRemark("备份失败：" + e.getMessage());
            try {
                recordMapper.insert(record);
            } catch (RuntimeException ignore) {
                // 连失败记录都写不进去时，至少把原因抛给前端
            }
            if (e instanceof BizException biz) {
                throw biz;
            }
            throw new BizException(500, "备份失败：" + e.getMessage());
        }
    }

    /** 快照内容：表 → 列 + 行，整体一个 JSON 树。 */
    private record Snapshot(ObjectNode payload, int tableCount, long rowCount) {
    }

    private Snapshot dump(Long tenantId) throws SQLException {
        ObjectNode root = json.createObjectNode();
        root.put("format", FORMAT);
        root.put("createdAt", LocalDateTime.now().toString());
        root.put("tenantId", tenantId);
        ObjectNode tables = root.putObject("tables");

        int tableCount = 0;
        long rowCount = 0;
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData md = conn.getMetaData();
            String quote = md.getIdentifierQuoteString();
            if (quote == null || quote.isBlank()) {
                quote = "";
            }
            final String q = quote;
            for (String table : tables(md, conn.getCatalog())) {
                List<String> columns = new ArrayList<>();
                String tenantColumn = null;
                try (ResultSet rs = md.getColumns(conn.getCatalog(), null, table, "%")) {
                    while (rs.next()) {
                        String col = rs.getString("COLUMN_NAME");
                        columns.add(col);
                        if ("tenant_id".equalsIgnoreCase(col)) {
                            tenantColumn = col;
                        }
                    }
                }
                // 没有 tenant_id 的表（系统表、全局配置）不进快照，还原也无从隔离
                if (tenantColumn == null) {
                    continue;
                }
                String columnList = String.join(", ", columns.stream()
                        .map(c -> q + c + q).toList());
                String sql = "SELECT " + columnList + " FROM " + quote + table + quote
                        + " WHERE " + quote + tenantColumn + quote + " = ?";
                List<Object[]> rows = jdbc.query(sql, ps -> ps.setLong(1, tenantId), (rs, n) -> {
                    Object[] row = new Object[columns.size()];
                    for (int i = 0; i < columns.size(); i++) {
                        row[i] = normalizeOut(rs.getObject(i + 1));
                    }
                    return row;
                });
                ObjectNode node = tables.putObject(table);
                ArrayNode cols = node.putArray("columns");
                columns.forEach(cols::add);
                ArrayNode arr = node.putArray("rows");
                for (Object[] row : rows) {
                    ArrayNode line = arr.addArray();
                    for (Object v : row) {
                        if (v == null) {
                            line.addNull();
                        } else if (v instanceof Boolean b) {
                            line.add(b);
                        } else if (v instanceof Integer i) {
                            line.add(i);
                        } else if (v instanceof Long l) {
                            line.add(l);
                        } else if (v instanceof BigDecimal d) {
                            line.add(d);
                        } else if (v instanceof Double d) {
                            line.add(d);
                        } else {
                            line.add(String.valueOf(v));
                        }
                    }
                }
                tableCount++;
                rowCount += rows.size();
            }
        }
        return new Snapshot(root, tableCount, rowCount);
    }

    /** 统一出口值：时间转 ISO 字符串、二进制转 Base64，避免 JSON 里出现序列化差异。 */
    private Object normalizeOut(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof byte[] bytes) {
            return "base64:" + Base64.getEncoder().encodeToString(bytes);
        }
        if (v instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime().toString();
        }
        if (v instanceof java.sql.Date d) {
            return d.toLocalDate().toString();
        }
        if (v instanceof java.sql.Time t) {
            return t.toLocalTime().toString();
        }
        return v;
    }

    // ------------------------------------------------------------------ 还原

    public record RestoreResult(int tableCount, long rowCount, List<String> skippedTables) {
    }

    /**
     * 从上传的 JSON 快照还原当前门店数据。
     *
     * @param confirm 必须为 RESTORE，防止误点造成覆盖
     */
    public RestoreResult restore(MultipartFile file, String confirm, String operator) {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "请选择备份文件（.json）");
        }
        if (confirm == null || !"RESTORE".equals(confirm.trim())) {
            throw new BizException(400, "还原会覆盖当前门店业务数据，请在确认框输入 RESTORE");
        }
        if (file.getSize() > MAX_RESTORE_BYTES) {
            throw new BizException(400, "备份文件超过 200MB，请先在服务器上分拆或直接恢复磁盘文件");
        }
        Long tenantId = TenantContext.require();
        JsonNode root;
        try {
            root = json.readTree(file.getBytes());
        } catch (IOException e) {
            throw new BizException(400, "备份文件不是合法 JSON，请确认是从本系统下载的备份");
        }
        if (root == null || !FORMAT.equals(root.path("format").asText())) {
            throw new BizException(400, "备份文件格式不认识（需要 " + FORMAT + "）");
        }
        long fileTenant = root.path("tenantId").asLong(0);
        if (fileTenant != tenantId) {
            throw new BizException(400, "这份备份属于其他门店，不能在本门店还原");
        }
        JsonNode tables = root.path("tables");
        if (!tables.isObject() || tables.isEmpty()) {
            throw new BizException(400, "备份文件里没有任何业务数据表");
        }

        BackupConfig cfg = config();
        if (cfg.getAutoBeforeRestore() == null || cfg.getAutoBeforeRestore() == 1) {
            // 先留退路：还原后发现问题还能用这条快照回到还原前
            backup("PRE_RESTORE", "还原前自动备份", operator);
        }

        List<String> skipped = new ArrayList<>();
        int[] counter = new int[1];
        long rowCount = tx.execute(status -> restoreTables(tables, tenantId, skipped, counter));
        log.info("备份还原完成 tenant={} tables={} rows={} skipped={}",
                tenantId, counter[0], rowCount, skipped);
        return new RestoreResult(counter[0], rowCount, skipped);
    }

    private long restoreTables(JsonNode tables, Long tenantId, List<String> skipped, int[] counter)
            throws RuntimeException {
        long rowCount = 0;
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData md = conn.getMetaData();
            String quote = md.getIdentifierQuoteString();
            if (quote == null || quote.isBlank()) {
                quote = "";
            }
            final String q = quote;
            Set<String> existing = tables(md, conn.getCatalog());
            for (Map.Entry<String, JsonNode> entry : iterable(tables)) {
                String table = entry.getKey();
                if (!existing.contains(table)) {
                    skipped.add(table + "（当前版本没有这张表）");
                    continue;
                }
                Map<String, Integer> types = columnTypes(md, conn, table);
                String tenantColumn = findTenantColumn(md, conn, table);
                if (tenantColumn == null) {
                    skipped.add(table + "（非门店数据表，跳过）");
                    continue;
                }
                JsonNode node = entry.getValue();
                List<String> fileCols = new ArrayList<>();
                node.path("columns").forEach(c -> fileCols.add(c.asText()));
                List<String> cols = new ArrayList<>();
                for (String c : fileCols) {
                    if (types.containsKey(c.toUpperCase(Locale.ROOT))) {
                        cols.add(c);
                    }
                }
                if (cols.isEmpty()) {
                    skipped.add(table + "（列对不上）");
                    continue;
                }
                // 先清空本门店旧数据，保证「还原」就是还原，不是合并
                jdbc.update("DELETE FROM " + quote + table + quote
                        + " WHERE " + quote + tenantColumn + quote + " = ?", tenantId);

                String sql = "INSERT INTO " + quote + table + quote + " ("
                        + String.join(", ", cols.stream().map(c -> q + c + q).toList())
                        + ") VALUES (" + String.join(", ", cols.stream().map(c -> "?").toList()) + ")";
                List<Object[]> batch = new ArrayList<>();
                for (JsonNode line : node.path("rows")) {
                    Object[] args = new Object[cols.size()];
                    for (int i = 0; i < cols.size(); i++) {
                        JsonNode v = i < line.size() ? line.get(i) : null;
                        String col = cols.get(i);
                        Integer type = types.get(col.toUpperCase(Locale.ROOT));
                        args[i] = convertIn(v, type);
                    }
                    batch.add(args);
                }
                if (!batch.isEmpty()) {
                    jdbc.batchUpdate(sql, batch);
                    rowCount += batch.size();
                }
                counter[0]++;
            }
        } catch (SQLException e) {
            throw new BizException(500, "还原失败，已回滚：" + e.getMessage());
        }
        return rowCount;
    }

    private Iterable<Map.Entry<String, JsonNode>> iterable(JsonNode tables) {
        return tables::fields;
    }

    /** 入参按目标列类型还原，旧快照里的字符串时间也能落回 DATETIME。 */
    private Object convertIn(JsonNode v, Integer sqlType) {
        if (v == null || v.isNull() || v.isMissingNode()) {
            return null;
        }
        int type = sqlType == null ? Types.OTHER : sqlType;
        try {
            switch (type) {
                case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE:
                    return parseDateTime(v.asText());
                case Types.DATE:
                    return LocalDate.parse(v.asText());
                case Types.TIME:
                    return LocalTime.parse(v.asText());
                case Types.BOOLEAN, Types.BIT:
                    return v.isBoolean() ? v.asBoolean() : "1".equals(v.asText());
                case Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY, Types.BLOB:
                    String s = v.asText();
                    return s.startsWith("base64:")
                            ? Base64.getDecoder().decode(s.substring(7)) : s.getBytes();
                case Types.NUMERIC, Types.DECIMAL:
                    return v.isNumber() ? v.decimalValue() : new BigDecimal(v.asText());
                case Types.INTEGER, Types.SMALLINT, Types.TINYINT:
                    return v.isNumber() ? v.intValue() : Integer.valueOf(v.asText());
                case Types.BIGINT:
                    return v.isNumber() ? v.longValue() : Long.valueOf(v.asText());
                case Types.DOUBLE, Types.FLOAT, Types.REAL:
                    return v.isNumber() ? v.doubleValue() : Double.valueOf(v.asText());
                case Types.CLOB:
                    return v.asText();
                default:
                    return v.isTextual() ? v.asText() : v.toString();
            }
        } catch (RuntimeException e) {
            throw new BizException(400, "备份里有无法转换的值（" + v + "），已回滚，未改动现有数据");
        }
    }

    private Object parseDateTime(String text) {
        String t = text.trim().replace(' ', 'T');
        try {
            return LocalDateTime.parse(t);
        } catch (RuntimeException e) {
            // 带毫秒偏移或 Z 结尾的兼容处理
            String cut = t.length() > 19 ? t.substring(0, 19) : t;
            return LocalDateTime.parse(cut);
        }
    }

    private Set<String> tables(DatabaseMetaData md, String catalog) throws SQLException {
        Set<String> out = new LinkedHashSet<>();
        try (ResultSet rs = md.getTables(catalog, null, "%", new String[]{"TABLE"})) {
            while (rs.next()) {
                String name = rs.getString("TABLE_NAME");
                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.startsWith("sys_") || EXCLUDED_TABLES.contains(lower)) {
                    continue;
                }
                out.add(name);
            }
        }
        return out;
    }

    private Map<String, Integer> columnTypes(DatabaseMetaData md, Connection conn, String table)
            throws SQLException {
        Map<String, Integer> out = new LinkedHashMap<>();
        try (ResultSet rs = md.getColumns(conn.getCatalog(), null, table, "%")) {
            while (rs.next()) {
                out.put(rs.getString("COLUMN_NAME").toUpperCase(Locale.ROOT), rs.getInt("DATA_TYPE"));
            }
        }
        return out;
    }

    private String findTenantColumn(DatabaseMetaData md, Connection conn, String table)
            throws SQLException {
        try (ResultSet rs = md.getColumns(conn.getCatalog(), null, table, "%")) {
            while (rs.next()) {
                String col = rs.getString("COLUMN_NAME");
                if ("tenant_id".equalsIgnoreCase(col)) {
                    return col;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 下载 / 删除

    /** 读取备份文件内容（下载用）。 */
    public record BackupFile(BackupRecord record, byte[] bytes) {
    }

    public BackupFile download(Long id) {
        BackupRecord record = requireRecord(id);
        Path file = Paths.get(record.getDir() == null ? "" : record.getDir(), record.getFileName());
        if (record.getFileName() == null || !Files.exists(file)) {
            throw new BizException(404, "备份文件已不在磁盘上（可能被手工移动或清理）");
        }
        try {
            return new BackupFile(record, Files.readAllBytes(file));
        } catch (IOException e) {
            throw new BizException(500, "读取备份文件失败：" + e.getMessage());
        }
    }

    public void delete(Long id) {
        BackupRecord record = requireRecord(id);
        Path file = Paths.get(record.getDir() == null ? "" : record.getDir(), record.getFileName());
        try {
            if (record.getFileName() != null) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            log.warn("备份文件删除失败 {}", file, e);
        }
        recordMapper.deleteById(record.getId());
    }

    private BackupRecord requireRecord(Long id) {
        BackupRecord record = recordMapper.selectById(id);
        if (record == null || !TenantContext.require().equals(record.getTenantId())) {
            throw new BizException(404, "备份记录不存在");
        }
        return record;
    }

    // ------------------------------------------------------------------ 杂项

    private Path resolveDir(BackupConfig cfg) {
        String custom = cfg.getDir();
        Path dir = custom != null && !custom.isBlank()
                ? Paths.get(custom)
                : (defaultDir != null && !defaultDir.isBlank()
                ? Paths.get(defaultDir)
                : Paths.get(System.getProperty("user.dir"), "backups"));
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new BizException(500, "备份目录不可用：" + dir + "（" + e.getMessage() + "）");
        }
        if (!Files.isWritable(dir)) {
            throw new BizException(500, "备份目录不可写：" + dir);
        }
        return dir;
    }

    /** 过期清理：只删超过保留天数的历史文件，本次刚生成的记录永不清理。 */
    private void cleanup(Long tenantId, int keepDays, Long keepId) {
        if (keepDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(keepDays);
        List<BackupRecord> stale = recordMapper.selectList(new LambdaQueryWrapper<BackupRecord>()
                .eq(BackupRecord::getTenantId, tenantId)
                .lt(BackupRecord::getCreatedAt, cutoff));
        for (BackupRecord r : stale) {
            if (r.getId().equals(keepId)) {
                continue;
            }
            if (r.getFileName() != null) {
                try {
                    Files.deleteIfExists(Paths.get(r.getDir() == null ? "" : r.getDir(), r.getFileName()));
                } catch (IOException e) {
                    log.warn("清理旧备份失败 {}", r.getFileName(), e);
                }
            }
            recordMapper.deleteById(r.getId());
            log.info("已清理过期备份 {}({})", r.getBackupNo(), r.getCreatedAt());
        }
    }

    /** 让上传的文件名落地时不会带出路径穿越。 */
    String safeName(String name) {
        if (name == null) {
            return "backup.json";
        }
        String base = Paths.get(name).getFileName().toString();
        return base.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
