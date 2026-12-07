package com.msjs.project.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.msjs.project.common.BizException;
import com.msjs.project.common.Constants;
import com.msjs.project.common.LoginUser;
import com.msjs.project.common.PageVO;
import com.msjs.project.common.UserContext;
import com.msjs.project.dto.BackupCreateDTO;
import com.msjs.project.dto.BackupPlanSaveDTO;
import com.msjs.project.entity.SysBackupPlan;
import com.msjs.project.entity.SysBackupRecord;
import com.msjs.project.mapper.SysBackupPlanMapper;
import com.msjs.project.mapper.SysBackupRecordMapper;
import com.msjs.project.service.BackupService;
import com.msjs.project.vo.BackupBrowseVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.sql.DataSource;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 系统数据备份与恢复服务实现
 * 备份：通过 JDBC 读取表结构与数据，生成 UTF-8 SQL 脚本落盘；
 * 恢复：按脚本内容反向执行 SQL，重建表结构与数据；
 * 备份目录：默认使用配置的备份根目录，管理员可通过目录浏览选择服务器任意可写目录。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BackupServiceImpl implements BackupService {

    /** 每批 INSERT 的行数，避免单条 SQL 过长 */
    private static final int INSERT_BATCH_SIZE = 200;
    /** 备份时间戳格式 */
    private static final DateTimeFormatter FILE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    /** 数值类型：直接输出原始值，不加引号 */
    private static final List<String> NUMERIC_TYPES = List.of(
            "tinyint", "smallint", "mediumint", "int", "integer", "bigint",
            "decimal", "numeric", "float", "double", "real", "year");
    /** 二进制类型：输出十六进制字面量 */
    private static final List<String> BINARY_TYPES = List.of(
            "binary", "varbinary", "tinyblob", "blob", "mediumblob", "longblob");

    private final SysBackupRecordMapper recordMapper;
    private final SysBackupPlanMapper planMapper;
    private final DataSource dataSource;

    /** 备份根目录（服务器路径），默认项目运行目录下 backup */
    @Value("${backup.root:./backup}")
    private String backupRoot;

    @Override
    public PageVO<SysBackupRecord> page(long pageNum, long pageSize, LocalDate startDate, LocalDate endDate) {
        Page<SysBackupRecord> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SysBackupRecord> wrapper = new LambdaQueryWrapper<SysBackupRecord>()
                .ge(startDate != null, SysBackupRecord::getBackupTime,
                        startDate == null ? null : startDate.atStartOfDay())
                .lt(endDate != null, SysBackupRecord::getBackupTime,
                        endDate == null ? null : endDate.plusDays(1).atStartOfDay())
                .orderByDesc(SysBackupRecord::getBackupTime)
                .orderByDesc(SysBackupRecord::getId);
        return PageVO.of(recordMapper.selectPage(page, wrapper));
    }

    @Override
    public Long create(BackupCreateDTO dto) {
        String remark = dto.getRemark() == null || dto.getRemark().isBlank() ? null : dto.getRemark().trim();
        return createBackup(dto.getPath(), remark, Constants.BACKUP_TYPE_MANUAL, currentUsername());
    }

    @Override
    public void delete(Long id) {
        SysBackupRecord record = requireRecord(id);
        Path file = Paths.get(record.getBackupPath()).toAbsolutePath().normalize();
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("备份文件删除失败：{}，{}", file, e.getMessage());
        }
        recordMapper.deleteById(id);
    }

    @Override
    public void restore(Long id) {
        SysBackupRecord record = requireRecord(id);
        restoreFile(requireBackupFile(record));
    }

    @Override
    public void restoreUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择备份文件");
        }
        String originalName = file.getOriginalFilename();
        String lowerName = originalName == null ? "" : originalName.toLowerCase(Locale.ROOT);
        if (!lowerName.endsWith(".bak") && !lowerName.endsWith(".sql")) {
            throw new BizException("仅支持 .bak 或 .sql 备份文件");
        }
        // 外部文件先落到备份根目录的临时文件，恢复完成后立即删除
        Path tempFile = rootPath().resolve("upload_restore_"
                + LocalDateTime.now().format(FILE_TIME_FORMAT) + "_" + System.nanoTime() + ".bak");
        try {
            file.transferTo(tempFile.toFile());
        } catch (Exception e) {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException ignored) {
                // 忽略清理异常
            }
            throw new BizException("备份文件上传失败：" + e.getMessage());
        }
        try {
            restoreFile(tempFile);
        } finally {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException e) {
                log.warn("临时备份文件删除失败：{}", tempFile);
            }
        }
    }

    /** 执行 SQL 脚本恢复数据库 */
    private void restoreFile(Path file) {
        try (Connection conn = dataSource.getConnection()) {
            terminateOtherConnections(conn);
            try {
                // 脚本由备份功能生成，包含 DROP TABLE / CREATE TABLE / INSERT，恢复后数据回到备份时点
                ScriptUtils.executeSqlScript(conn,
                        new EncodedResource(new FileSystemResource(file), StandardCharsets.UTF_8));
                log.info("数据库已从备份恢复：{}", file);
            } finally {
                // 恢复失败时脚本可能未执行到末尾，连接归池前重置外键检查开关
                try (Statement st = conn.createStatement()) {
                    st.execute("SET FOREIGN_KEY_CHECKS = 1");
                }
            }
        } catch (Exception e) {
            log.error("数据库恢复失败：{}", file, e);
            throw new BizException("恢复失败：" + e.getMessage());
        }
    }

    /** 恢复前尽力终止其它数据库连接，避免旧连接持有元数据锁阻塞覆盖还原 */
    private void terminateOtherConnections(Connection conn) {
        List<Long> connectionIds = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT ID FROM INFORMATION_SCHEMA.PROCESSLIST "
                     + "WHERE ID <> CONNECTION_ID() AND USER <> 'system user'")) {
            while (rs.next()) {
                connectionIds.add(rs.getLong(1));
            }
        } catch (SQLException e) {
            log.warn("读取数据库连接列表失败，跳过连接清理：{}", e.getMessage());
            return;
        }
        int killed = 0;
        for (Long id : connectionIds) {
            try (Statement st = conn.createStatement()) {
                st.execute("KILL " + id);
                killed++;
            } catch (SQLException e) {
                log.debug("终止数据库连接 {} 失败：{}", id, e.getMessage());
            }
        }
        log.info("恢复前已终止 {} 个其它数据库连接", killed);
    }

    @Override
    public Path getBackupFile(Long id) {
        return requireBackupFile(requireRecord(id));
    }

    @Override
    public SysBackupPlan getPlan() {
        SysBackupPlan plan = latestPlan();
        if (plan != null) {
            return plan;
        }
        // 未配置时返回默认计划，前端弹窗直接回填默认值
        SysBackupPlan defaultPlan = new SysBackupPlan();
        defaultPlan.setStartDate(LocalDate.now());
        defaultPlan.setFrequencyDays(1);
        defaultPlan.setBackupTime("01:00");
        defaultPlan.setBackupPath(rootPath().toString());
        defaultPlan.setStopped(Constants.BACKUP_PLAN_RUNNING);
        return defaultPlan;
    }

    @Override
    public void savePlan(BackupPlanSaveDTO dto) {
        // 保存计划时即创建备份目录，避免到执行时间才因目录不存在失败
        Path dir = resolveDir(dto.getBackupPath(), true);
        SysBackupPlan plan = latestPlan();
        boolean insert = plan == null;
        if (insert) {
            plan = new SysBackupPlan();
            plan.setCreateTime(LocalDateTime.now());
        }
        plan.setStartDate(dto.getStartDate());
        plan.setFrequencyDays(dto.getFrequencyDays());
        plan.setBackupTime(dto.getBackupTime());
        plan.setBackupPath(dir.toString());
        plan.setStopped(dto.getStopped());
        if (insert) {
            planMapper.insert(plan);
        } else {
            planMapper.updateById(plan);
        }
    }

    @Override
    public BackupBrowseVO browse(String path) {
        Path root = rootPath();
        Path current;
        String text = path == null ? "" : path.trim();
        if (text.isEmpty()) {
            current = root;
        } else {
            Path target = Paths.get(text);
            if (!target.isAbsolute()) {
                target = root.resolve(target);
            }
            current = target.normalize();
            if (!Files.isDirectory(current)) {
                throw new BizException("目录不存在：" + current);
            }
        }
        BackupBrowseVO vo = new BackupBrowseVO();
        vo.setCurrentPath(current.toString());
        vo.setDefaultPath(root.toString());
        Path parent = current.getParent();
        vo.setParentPath(parent == null ? null : parent.toString());
        List<BackupBrowseVO.DirItem> dirs = new ArrayList<>();
        try (Stream<Path> stream = Files.list(current)) {
            stream.filter(Files::isDirectory)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(p -> {
                        BackupBrowseVO.DirItem item = new BackupBrowseVO.DirItem();
                        item.setName(p.getFileName().toString());
                        item.setPath(p.toString());
                        dirs.add(item);
                    });
        } catch (IOException e) {
            throw new BizException("目录读取失败：" + e.getMessage());
        }
        vo.setDirs(dirs);
        // 服务器磁盘根目录，便于切换到默认备份目录之外的磁盘
        List<String> roots = new ArrayList<>();
        for (java.io.File fileRoot : java.io.File.listRoots()) {
            roots.add(fileRoot.getAbsolutePath());
        }
        vo.setRoots(roots);
        return vo;
    }

    @Override
    public String defaultPath() {
        return rootPath().toString();
    }

    @Override
    public void executeScheduledBackup() {
        SysBackupPlan plan = latestPlan();
        if (plan == null || plan.getStopped() == null || plan.getStopped() == Constants.BACKUP_PLAN_STOPPED) {
            return;
        }
        if (plan.getStartDate() == null || plan.getFrequencyDays() == null
                || plan.getFrequencyDays() < 1 || plan.getBackupTime() == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDate startDate = plan.getStartDate();
        if (now.toLocalDate().isBefore(startDate)) {
            return;
        }
        long days = ChronoUnit.DAYS.between(startDate, now.toLocalDate());
        if (days % plan.getFrequencyDays() != 0) {
            return;
        }
        LocalTime executeTime;
        try {
            executeTime = LocalTime.parse(plan.getBackupTime());
        } catch (Exception e) {
            log.warn("备份计划时间格式错误：{}", plan.getBackupTime());
            return;
        }
        LocalDateTime scheduledTime = LocalDateTime.of(now.toLocalDate(), executeTime);
        if (now.isBefore(scheduledTime)) {
            return;
        }
        // 同一时间点只执行一次，避免定时轮询重复备份
        if (plan.getLastExecuteTime() != null && !plan.getLastExecuteTime().isBefore(scheduledTime)) {
            return;
        }
        try {
            createBackup(plan.getBackupPath(), "定时自动备份", Constants.BACKUP_TYPE_AUTO, "系统");
            log.info("备份计划执行成功，执行时间：{}", now);
        } catch (Exception e) {
            log.error("备份计划执行失败", e);
        } finally {
            planMapper.update(null, new LambdaUpdateWrapper<SysBackupPlan>()
                    .eq(SysBackupPlan::getId, plan.getId())
                    .set(SysBackupPlan::getLastExecuteTime, now));
        }
    }

    /** 执行一次备份：校验目录、生成 SQL 文件、写入备份记录 */
    private Long createBackup(String pathText, String remark, String backupType, String operator) {
        Path dir = resolveDir(pathText, true);
        Path file = buildBackupFile(dir);
        try {
            writeDump(file);
            SysBackupRecord record = new SysBackupRecord();
            record.setFileName(file.getFileName().toString());
            record.setBackupType(backupType);
            record.setBackupPath(file.toString());
            record.setFileSize(Files.size(file));
            record.setRemark(remark);
            record.setBackupTime(LocalDateTime.now());
            record.setCreateBy(operator);
            record.setCreateTime(LocalDateTime.now());
            recordMapper.insert(record);
            return record.getId();
        } catch (Exception e) {
            // 备份失败时清理半成品文件，避免占用磁盘
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // 忽略清理异常
            }
            log.error("数据库备份失败：{}", file, e);
            throw new BizException("备份失败：" + e.getMessage());
        }
    }

    /** 生成备份文件名：前缀 + 时间戳 + 后缀，重名时追加序号 */
    private Path buildBackupFile(Path dir) {
        String baseName = Constants.BACKUP_FILE_PREFIX
                + LocalDateTime.now().format(FILE_TIME_FORMAT);
        Path file = dir.resolve(baseName + Constants.BACKUP_FILE_SUFFIX);
        int index = 1;
        while (Files.exists(file)) {
            file = dir.resolve(baseName + "_" + index + Constants.BACKUP_FILE_SUFFIX);
            index++;
        }
        return file;
    }

    /**
     * 通过 JDBC 导出当前库的表结构与数据，生成可直接执行的 SQL 脚本。
     * 不依赖服务器安装 mysqldump，部署环境无客户端工具时同样可用。
     */
    private void writeDump(Path file) throws SQLException, IOException {
        try (Connection conn = dataSource.getConnection();
             BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            String database = conn.getCatalog();
            if (database == null || database.isBlank()) {
                throw new SQLException("无法识别当前数据库名称");
            }
            writer.write("-- 民生建设项目管理平台 数据备份\n");
            writer.write("-- 数据库：" + database + "\n");
            writer.write("-- 备份时间：" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + "\n\n");
            writer.write("SET NAMES utf8mb4;\n");
            writer.write("SET FOREIGN_KEY_CHECKS = 0;\n\n");

            List<String> tables = listTables(conn, database);
            // 先重建全部表结构，再写入数据，避免外键依赖顺序问题
            for (String table : tables) {
                writer.write("DROP TABLE IF EXISTS `" + escapeIdentifier(table) + "`;\n");
                writer.write(showCreateTable(conn, table) + ";\n\n");
            }
            for (String table : tables) {
                dumpTableData(conn, writer, database, table);
            }
            writer.write("SET FOREIGN_KEY_CHECKS = 1;\n");
        }
    }

    /** 查询当前库全部业务表 */
    private List<String> listTables(Connection conn, String database) throws SQLException {
        List<String> tables = new ArrayList<>();
        String sql = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_TYPE = 'BASE TABLE' ORDER BY TABLE_NAME";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, database);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tables.add(rs.getString(1));
                }
            }
        }
        return tables;
    }

    /** 查询表列信息，跳过数据库自动生成列 */
    private List<ColumnInfo> listColumns(Connection conn, String database, String table) throws SQLException {
        List<ColumnInfo> columns = new ArrayList<>();
        String sql = "SELECT COLUMN_NAME, DATA_TYPE, EXTRA FROM INFORMATION_SCHEMA.COLUMNS "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, database);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String extra = rs.getString(3);
                    if (extra != null && extra.toUpperCase(Locale.ROOT).contains("GENERATED")) {
                        continue;
                    }
                    ColumnInfo info = new ColumnInfo();
                    info.name = rs.getString(1);
                    info.dataType = rs.getString(2);
                    columns.add(info);
                }
            }
        }
        return columns;
    }

    /** 获取建表语句 */
    private String showCreateTable(Connection conn, String table) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SHOW CREATE TABLE `" + escapeIdentifier(table) + "`")) {
            if (rs.next()) {
                return rs.getString(2);
            }
        }
        throw new SQLException("无法获取表结构：" + table);
    }

    /** 导出单表数据为批量 INSERT 语句 */
    private void dumpTableData(Connection conn, BufferedWriter writer, String database, String table)
            throws SQLException, IOException {
        List<ColumnInfo> columns = listColumns(conn, database, table);
        if (columns.isEmpty()) {
            return;
        }
        String columnList = columns.stream()
                .map(c -> "`" + escapeIdentifier(c.name) + "`")
                .collect(Collectors.joining(", "));
        String selectSql = "SELECT " + columnList + " FROM `" + escapeIdentifier(table) + "`";
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(selectSql)) {
            List<String> rows = new ArrayList<>();
            while (rs.next()) {
                StringBuilder row = new StringBuilder("(");
                for (int i = 0; i < columns.size(); i++) {
                    if (i > 0) {
                        row.append(", ");
                    }
                    row.append(formatValue(rs, i + 1, columns.get(i).dataType));
                }
                row.append(")");
                rows.add(row.toString());
                if (rows.size() >= INSERT_BATCH_SIZE) {
                    writeInsert(writer, table, columnList, rows);
                    rows.clear();
                }
            }
            writeInsert(writer, table, columnList, rows);
        }
    }

    /** 输出一批 INSERT 语句 */
    private void writeInsert(BufferedWriter writer, String table, String columnList, List<String> rows)
            throws IOException {
        if (rows.isEmpty()) {
            return;
        }
        writer.write("INSERT INTO `" + escapeIdentifier(table) + "` (" + columnList + ") VALUES\n");
        for (int i = 0; i < rows.size(); i++) {
            writer.write(rows.get(i));
            writer.write(i == rows.size() - 1 ? ";\n" : ",\n");
        }
        writer.write("\n");
    }

    /** 按数据库字段类型格式化字面量 */
    private String formatValue(ResultSet rs, int index, String dataType) throws SQLException {
        String type = dataType == null ? "" : dataType.toLowerCase(Locale.ROOT);
        if (NUMERIC_TYPES.contains(type)) {
            String value = rs.getString(index);
            return value == null ? "NULL" : value;
        }
        if ("bit".equals(type)) {
            byte[] bytes = rs.getBytes(index);
            if (bytes == null) {
                return "NULL";
            }
            long value = 0;
            for (byte b : bytes) {
                value = (value << 8) | (b & 0xff);
            }
            return Long.toString(value);
        }
        if (BINARY_TYPES.contains(type)) {
            byte[] bytes = rs.getBytes(index);
            return bytes == null ? "NULL" : "0x" + HexFormat.of().formatHex(bytes);
        }
        return quote(rs.getString(index));
    }

    /** 字符串字面量转义：反斜杠、单引号、换行等特殊字符 */
    private String quote(String value) {
        if (value == null) {
            return "NULL";
        }
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('\'');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '\'' -> sb.append("''");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\0' -> sb.append("\\0");
                case '\u001a' -> sb.append("\\Z");
                default -> sb.append(c);
            }
        }
        sb.append('\'');
        return sb.toString();
    }

    /** 表名/列名转义，防止反引号破坏 SQL */
    private String escapeIdentifier(String identifier) {
        return identifier.replace("`", "``");
    }

    /** 查询备份记录，不存在抛出业务异常 */
    private SysBackupRecord requireRecord(Long id) {
        SysBackupRecord record = recordMapper.selectById(id);
        if (record == null) {
            throw new BizException("备份记录不存在");
        }
        return record;
    }

    /** 校验备份文件存在 */
    private Path requireBackupFile(SysBackupRecord record) {
        Path file = Paths.get(record.getBackupPath()).toAbsolutePath().normalize();
        if (!Files.isRegularFile(file)) {
            throw new BizException("备份文件不存在或已被删除");
        }
        return file;
    }

    /** 最近一条备份计划（全局仅一条） */
    private SysBackupPlan latestPlan() {
        return planMapper.selectOne(new LambdaQueryWrapper<SysBackupPlan>()
                .orderByDesc(SysBackupPlan::getId)
                .last("LIMIT 1"));
    }

    /** 备份根目录，不存在时自动创建 */
    private Path rootPath() {
        Path root = Paths.get(backupRoot).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new BizException("备份根目录创建失败：" + e.getMessage());
        }
        return root;
    }

    /** 解析备份目录：允许服务器任意可写目录，相对路径按备份根目录解析 */
    private Path resolveDir(String rawPath, boolean create) {
        Path root = rootPath();
        String text = rawPath == null ? "" : rawPath.trim();
        Path dir = text.isEmpty() ? root : Paths.get(text);
        if (!dir.isAbsolute()) {
            dir = root.resolve(dir);
        }
        dir = dir.normalize();
        if (create) {
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                throw new BizException("备份目录创建失败：" + e.getMessage());
            }
        } else if (!Files.isDirectory(dir)) {
            throw new BizException("目录不存在：" + dir);
        }
        return dir;
    }

    /** 当前登录账号，定时任务无上下文时返回“系统” */
    private String currentUsername() {
        LoginUser user = UserContext.get();
        return user == null ? "系统" : user.getUsername();
    }

    /** 列元数据 */
    private static class ColumnInfo {
        private String name;
        private String dataType;
    }
}
